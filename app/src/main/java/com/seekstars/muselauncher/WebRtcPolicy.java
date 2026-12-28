package com.seekstars.muselauncher;

import android.webkit.WebView;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.util.Collections;

/** 在页面脚本执行前屏蔽建连入口，保留本地音视频采集和播放能力。 */
final class WebRtcPolicy {
    private WebRtcPolicy() {}

    private static final String BLOCK = """
            (() => {
              const keys = ['RTCPeerConnection', 'webkitRTCPeerConnection',
                  'mozRTCPeerConnection', 'RTCIceGatherer', 'RTCIceTransport',
                  'RTCDtlsTransport', 'RTCTransport'];
              const guarded = new WeakSet();
              const seenFrames = new WeakSet();
              const define = Object.defineProperty;
              const describe = Object.getOwnPropertyDescriptor;
              const apply = Reflect.apply;
              const listen = EventTarget.prototype.addEventListener;

              function protectFrames(win) {
                // 插入时仅处理新建的窗口，避免普通 DOM 更新反复访问跨域文档。
                // 同一窗口后续导航仍由文档启动脚本、load 和 getter 按文档处理。
                for (let i = 0, count = win.length; i < count; i++) {
                  const child = win[i];
                  if (!child || seenFrames.has(child)) continue;
                  seenFrames.add(child);
                  protect(child);
                }
              }

              function onFrameLoad(event) {
                const frame = event.target;
                if (frame?.localName === 'iframe' || frame?.localName === 'frame') {
                  protect(frame.contentWindow);
                }
              }

              function listenForFrameLoads(doc) {
                apply(listen, doc, ['load', onFrameLoad, true]);
              }

              // open 会清空监听器但复用 Document。write/writeln 也能隐式打开新文档，
              // 解析器创建的帧不经过 DOM 插入方法，重写前后帧数还可能相同。
              function watchRewrites(win) {
                const proto = win.Document.prototype;
                const write = proto.write;
                for (const key of ['open', 'write', 'writeln']) {
                  const desc = describe(proto, key);
                  if (!desc?.value || !desc.configurable) continue;
                  define(proto, key, {...desc, value: function(...args) {
                    // 隐式重写时，首个帧的 load 可能在原生写入返回前同步触发。
                    // 先用空串让浏览器自行决定是否打开文档，保留异步脚本写入限制。
                    // 有默认 Trusted Types 策略或需要参数转换时只执行原调用，
                    // 避免重复触发页面策略，或在参数转换失败前清空旧页面。
                    if (key !== 'open' && this.readyState !== 'loading' && this.defaultView
                        && !this.defaultView.trustedTypes?.defaultPolicy
                        && args.every(arg => typeof arg === 'string')) {
                      apply(write, this, ['']);
                      listenForFrameLoads(this);
                    }
                    const result = apply(desc.value, this, args);
                    // 三参数 open 是 window.open 的别名。
                    if (key === 'open' && result !== this) return result;
                    const owner = this.defaultView;
                    if (owner) {
                      listenForFrameLoads(this);
                      protectFrames(owner);
                    }
                    return result;
                  }});
                }
              }

              // 带 src/srcdoc 的帧在导航完成前也有一个同步可见的空白窗口。
              // 替换和移动已有节点时子窗口总数可能不变，不能据此跳过新文档。
              function watchInsertion(proto, key, method = 'value') {
                if (!proto) return;
                const desc = describe(proto, key);
                const original = desc?.[method];
                if (!original || !desc.configurable) return;
                const range = key === 'insertNode' || key === 'surroundContents';
                define(proto, key, {...desc, [method]: function(...args) {
                  const result = apply(original, this, args);
                  // 节点可以被其他文档接收，原型所在的窗口未必是插入目标。
                  const target = range ? this.commonAncestorContainer : this;
                  // replaceWith 和 outerHTML 返回时目标自身可能已经离开文档。
                  const owner = (target.ownerDocument || target).defaultView;
                  if (owner?.length) protectFrames(owner);
                  return result;
                }});
              }

              // 初始空白文档可能没有触发 WebView 的文档启动脚本。
              // WindowProxy 会跨导航复用，按文档去重，跨域文档由自身的启动脚本处理。
              function protect(win) {
                if (!win) return;
                let doc;
                try { doc = win.document; } catch (_) { return; }
                if (!doc || guarded.has(doc)) return;
                guarded.add(doc);
                // 正常导航后的同源文档已由自己的启动脚本处理，无需重复包装原型。
                const peer = describe(win, 'RTCPeerConnection');
                if (peer && !peer.configurable && !peer.writable && peer.value === undefined) return;
                for (const key of keys) {
                  if (!(key in win)) continue;
                  try {
                    define(win, key, {value: undefined, writable: false, configurable: false});
                  } catch (_) {
                    try { delete win[key]; } catch (_) {}
                  }
                }

                // 在页面的 onload 回调前处理空白帧，包括通过 window.frames 访问的帧。
                listenForFrameLoads(doc);
                watchRewrites(win);
                // 初始 HTML 的解析不经过 DOM 插入方法。解析器执行后续脚本前，
                // 在微任务检查点处理已经出现、还在等待导航的窗口。
                if (doc.readyState === 'loading') {
                  const observer = new MutationObserver(() => {
                    if (doc.defaultView !== win) {
                      observer.disconnect();
                      return;
                    }
                    if (win.length) protectFrames(win);
                    if (doc.readyState !== 'loading') observer.disconnect();
                  });
                  observer.observe(doc, {childList: true, subtree: true});
                }

                // 同步读取时不能等 MutationObserver 回调。保留原生 getter 的返回值和跨域行为。
                for (const type of [win.HTMLIFrameElement, win.HTMLFrameElement]) {
                  if (!type) continue;
                  for (const prop of ['contentWindow', 'contentDocument']) {
                    const desc = describe(type.prototype, prop);
                    if (!desc?.get || !desc.configurable) continue;
                    const read = desc.get;
                    define(type.prototype, prop, {...desc, get() {
                      const value = apply(read, this, []);
                      protect(prop === 'contentWindow' ? value : value?.defaultView);
                      return value;
                    }});
                  }
                }
                for (const key of ['appendChild', 'insertBefore', 'replaceChild']) {
                  watchInsertion(win.Node.prototype, key);
                }
                // Range 和混入的 DOM 方法由浏览器直接实现，不经过 Node 的包装。
                for (const key of ['insertNode', 'surroundContents']) {
                  watchInsertion(win.Range.prototype, key);
                }
                for (const type of [win.Element, win.Document, win.DocumentFragment]) {
                  for (const key of ['append', 'prepend', 'replaceChildren']) {
                    watchInsertion(type.prototype, key);
                  }
                }
                for (const type of [win.Element, win.CharacterData, win.DocumentType]) {
                  for (const key of ['before', 'after', 'replaceWith']) {
                    watchInsertion(type.prototype, key);
                  }
                }
                for (const key of ['insertAdjacentElement', 'insertAdjacentHTML']) {
                  watchInsertion(win.Element.prototype, key);
                }
                for (const type of [win.Element, win.ShadowRoot]) {
                  watchInsertion(type?.prototype, 'innerHTML', 'set');
                  watchInsertion(type?.prototype, 'setHTMLUnsafe');
                }
                watchInsertion(win.Element.prototype, 'outerHTML', 'set');
              }
              protect(globalThis);
            })();
            """;

    /** 必须在首次导航前调用。无法注册时由调用方停止加载，避免静默放行。 */
    static boolean install(WebView view, boolean blocked) {
        if (!blocked) return true;
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return false;
        try {
            WebViewCompat.addDocumentStartJavaScript(view, BLOCK, Collections.singleton("*"));
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}
