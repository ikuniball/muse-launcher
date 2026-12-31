package com.seekstars.muselauncher;

/** 只约束空间 iframe 的可用高度，让其内部固定在底部的操作栏也能完整显示。 */
final class SpaceViewport {
    private SpaceViewport() {}

    static final String SCRIPT = """
            (() => {
              if (window !== top || location.origin !== 'https://muse.ai' || !document.body) return;
              if (window.__museSpaceViewport) return window.__museSpaceViewport();
              const nav = 'nav,[role="navigation"]';
              const targets = 'iframe,' + nav;
              let active, pending = false;

              function coveredSpace() {
                if (!document.querySelector('iframe')) return;
                for (const el of document.querySelectorAll(nav)) {
                  const bar = el.getBoundingClientRect();
                  if (bar.width < innerWidth * .8 || bar.top < innerHeight * .6
                      || bar.top >= innerHeight || bar.bottom < innerHeight - 1) continue;
                  // Muse 可能同时挂着同尺寸的两层 iframe，其中一层没有 src。
                  // 按绘制顺序找导航条下面真正接收点击的全宽空间，忽略隐藏层和聊天小卡片。
                  const layers = document.elementsFromPoint(bar.left + bar.width / 2, bar.top + 1);
                  const index = layers.indexOf(el);
                  if (index < 0) continue;
                  const frame = layers.slice(index + 1).find(n => n.localName === 'iframe');
                  if (!frame) continue;
                  const r = frame.getBoundingClientRect();
                  if (r.width >= bar.width * .95 && r.top >= 0 && r.top < innerHeight * .5
                      && r.bottom <= innerHeight + 1) {
                    return {frame, inset:Math.ceil(r.bottom - bar.top) + 'px'};
                  }
                }
              }

              function update() {
                pending = false;
                const {frame, inset} = coveredSpace() || {};
                if (active && active.frame !== frame) {
                  for (const args of active.saved) active.frame.style.setProperty(...args);
                  active = null;
                }
                if (!frame) return;
                const style = frame.style;
                // 保持外框原位，只减少内部文档的视口。即使 iframe 贴底或有 min-height，
                // 下次测量的仍是原始交叠量，不会随调整反复缩小或跳动。
                active ??= {frame, saved:['box-sizing', 'padding-bottom'].map(name =>
                    [name, style.getPropertyValue(name), style.getPropertyPriority(name)])};
                if (style.boxSizing !== 'border-box') style.setProperty('box-sizing', 'border-box', 'important');
                if (style.paddingBottom !== inset) style.setProperty('padding-bottom', inset, 'important');
              }

              function schedule() {
                if (!pending) {
                  pending = true;
                  requestAnimationFrame(update);
                }
              }
              const sizes = new ResizeObserver(schedule);
              const attributes = new MutationObserver(schedule);
              function watch() {
                sizes.disconnect();
                attributes.disconnect();
                for (const el of document.querySelectorAll(targets)) {
                  sizes.observe(el);
                  attributes.observe(el, {attributes:true, attributeFilter:['src','class','style','hidden']});
                }
              }
              // 空间和底栏都可能由单页应用在加载结束后才挂载，聊天文本更新无需重新测量。
              new MutationObserver(records => {
                if (records.some(r => [...r.addedNodes, ...r.removedNodes].some(n =>
                    n.nodeType === 1 && (n.matches(targets) || n.querySelector(targets))))) {
                  watch();
                  schedule();
                }
              }).observe(document.body, {childList:true, subtree:true});
              window.addEventListener('resize', schedule);
              document.addEventListener('visibilitychange', schedule);
              window.__museSpaceViewport = update;
              watch();
              update();
            })();
            """;
}
