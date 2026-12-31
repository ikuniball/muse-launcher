package com.seekstars.muselauncher;

import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.ByteArrayInputStream;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

/** Exercise the actual Android WebView bridge with a local, account-free subscription fixture. */
@RunWith(AndroidJUnit4.class)
public class RailQuotaWebViewTest {
    @Test public void quotaFromSubscriptionBelongsToOneProbeAndDoesNotIncludePaidBalance() throws Exception {
        checkProbe("window.fetch=async(u,o)=>{if(u!=='/'||o.method!=='POST')throw Error('unexpected');"
                + "return response;};");
    }

    @Test public void staleActionRecoversFromLazySettingsBundle() throws Exception {
        checkProbe("const next='a'.repeat(42),chunk='https://muse.ai/_next/static/chunks/settings.js';"
                + "performance.getEntriesByType=()=>[];"
                + "let script=document.createElement('script');script.type='text/plain';"
                + "script.src=chunk;document.head.appendChild(script);"
                + "let calls=0;window.fetch=async(u,o)=>{"
                + "if(u===chunk)return {ok:true,text:async()=>"
                + "'(0,t.createServerReference)(\"'+next+'\",t.callServer,void 0,t.findSourceMapURL,\"fetchSubscriptionAction\")'};"
                + "if(u!=='/'||o.method!=='POST')throw Error('unexpected');"
                + "if(++calls===1)return {ok:false,status:409};"
                + "if(calls!==2||o.headers['Next-Action']!==next)throw Error('wrong retry');"
                + "return response;};");
    }

    @Test public void labelAndSubscriptionAgreeWhenSwitchingAccounts() throws Exception {
        long reset = LocalDateTime.of(2026, 12, 31, 21, 59)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        assertEquals(reset, subscriptionReset("usageRowSubtitle:'周限额重置时间：12月31日 21:59'"));
        assertEquals(reset, subscriptionReset("weeklyResetAt:" + reset / 1000));
        assertEquals(reset, subscriptionReset("usageRowSubtitle:'Dec 31 at 9:59 PM'"));
        assertEquals(reset, checkProbe("window.fetch=async()=>({ok:false});"
                + "document.body.innerHTML='<div role=dialog>周限额 已使用75% 周限额重置时间：12月31日 21:59</div>';"));
    }

    @Test public void dateOnlyCannotInventOrMaskAnExactDeadline() throws Exception {
        assertEquals(0, subscriptionReset("usageRowSubtitle:'12月31日'"));
        assertEquals(0, subscriptionReset("weeklyResetAt:'2026-12-31'"));
        long next = LocalDateTime.of(2027, 1, 1, 0, 15)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        assertEquals(next, subscriptionReset("weeklyResetAt:'2026-12-31',usageRowSubtitle:'1月1日 00:15 重置'"));
    }

    private long subscriptionReset(String fields) throws Exception {
        return checkProbe("window.fetch=async()=>({ok:true,text:async()=>JSON.stringify({"
                + "subscription:{usage:{percentUsed:75}," + fields + "}})});");
    }

    private long checkProbe(String mockFetch) throws Exception {
        long now = LocalDateTime.of(2026, 12, 31, 17, 30)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        CountDownLatch result = new CountDownLatch(1);
        AtomicReference<String> payload = new AtomicReference<>();
        WebView web = AndroidTestSupport.onMain(() -> {
            WebView v = new WebView(AndroidTestSupport.targetContext());
            v.getSettings().setJavaScriptEnabled(true);
            v.addJavascriptInterface(new Object() {
                @JavascriptInterface public void onPoolEvent(String value) {
                    payload.set(value);
                    result.countDown();
                }
            }, "MusePool");
            v.setWebViewClient(new WebViewClient() {
                @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
                    return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
                }
                @Override public void onPageFinished(WebView v, String url) {
                    v.evaluateJavascript(MergedPoolBridgeHelper.buildRailQuotaProbeScript("fixture"), null);
                }
            });
            String html = "<body><script>Object.defineProperty(document,'hidden',{value:false});"
                    + "const now=" + now + ";"
                    + "window.Date=class extends Date {constructor(...args){super(...(args.length?args:[now]));}"
                    + "static now(){return now;}};"
                    + "const response={ok:true,text:async()=>'1:'+JSON.stringify({subscription:{"
                    + "usage:{percentUsed:75,quotaStatus:'LOW'},topupBalance:999999}})};"
                    + mockFetch + "</script>";
            v.loadDataWithBaseURL("https://muse.ai/", html, "text/html", "utf-8", null);
            return v;
        });
        try {
            assertTrue("No quota event from WebView", result.await(10, TimeUnit.SECONDS));
            MergedPoolBridgeHelper.ParsedPoolEvent e = MergedPoolBridgeHelper.parsePoolEvent(payload.get());
            assertNotNull(e);
            assertEquals("RAIL_WEEKLY_QUOTA", e.type);
            assertEquals("fixture", e.token);
            assertEquals(25, MergedPoolBridgeHelper.remainingWeeklyQuota(
                    e.weeklyPercentUsed, e.weeklyQuotaStatus, e.weeklyResetAtMs, now));
            assertFalse(payload.get().contains("topup"));
            return e.weeklyResetAtMs;
        } finally {
            AndroidTestSupport.onMain(() -> { web.destroy(); return null; });
        }
    }
}
