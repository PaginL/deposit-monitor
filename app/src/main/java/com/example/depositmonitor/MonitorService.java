package com.example.depositmonitor;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MonitorService extends AccessibilityService {

    public static double threshold = 1.7305;
    public static String webhook = "https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=bd004daa-38a8-4ed4-8b88-b781ab4612cc";
    private static final long INTERVAL = 30000;
    private static final Pattern RATE = Pattern.compile("(\\d\\.\\d{4})\\s*%");

    private final Handler handler = new Handler(Looper.getMainLooper());
    private String lastKey = "";
    private Runnable task;

    @Override
    public void onCreate() {
        super.onCreate();
        SharedPreferences sp = getSharedPreferences("cfg", MODE_PRIVATE);
        threshold = parseDouble(sp.getString("threshold", "1.7305"), 1.7305);
        webhook = sp.getString("webhook", webhook);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null) {
            info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
            info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                    | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            setServiceInfo(info);
        }
        task = new Runnable() {
            @Override
            public void run() {
                try {
                    doOneRound();
                } catch (Exception e) {
                    Log.e("DepositMonitor", "err", e);
                }
                handler.postDelayed(this, INTERVAL);
            }
        };
        handler.post(task);
        Toast.makeText(this, "存单监控已启动", Toast.LENGTH_SHORT).show();
    }

    private void doOneRound() {
        clickByText("我要转让");
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                clickByText("我要买入");
            }
        }, 1500);
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                readAndJudge();
            }
        }, 3500);
    }

    private void readAndJudge() {
        final List<Double> hits = new ArrayList<Double>();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null) {
            collectRates(root, hits);
        }
        Log.d("DepositMonitor", "识别到命中: " + hits);
        if (hits.isEmpty()) {
            lastKey = "";
            return;
        }
        Collections.sort(hits, Collections.reverseOrder());
        StringBuilder keyBuilder = new StringBuilder();
        for (double r : hits) {
            keyBuilder.append(String.format("%.4f", r)).append("_");
        }
        String key = keyBuilder.toString();
        if (key.equals(lastKey)) {
            return;
        }
        lastKey = key;

        StringBuilder ratesText = new StringBuilder();
        for (int i = 0; i < hits.size(); i++) {
            if (i > 0) ratesText.append("、");
            ratesText.append(String.format("%.4f%%", hits.get(i)));
        }
        String msg = "发现高息存单！\n折算年化：" + ratesText +
                "\n阈值：" + threshold + "\n请尽快查看";
        pushWecom(msg);
    }

    private void collectRates(AccessibilityNodeInfo node, List<Double> out) {
        if (node == null) return;
        CharSequence t = node.getText();
        if (t != null) {
            Matcher m = RATE.matcher(t.toString());
            while (m.find()) {
                double v = parseDouble(m.group(1), 0);
                if (v > threshold) out.add(v);
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            collectRates(node.getChild(i), out);
        }
    }

    private void clickByText(String label) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(label);
        if (nodes == null) return;
        for (AccessibilityNodeInfo n : nodes) {
            if (n.isClickable()) {
                n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                return;
            }
            AccessibilityNodeInfo p = n.getParent();
            while (p != null) {
                if (p.isClickable()) {
                    p.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    return;
                }
                p = p.getParent();
            }
        }
    }

    private void pushWecom(final String msg) {
        if (webhook == null || webhook.trim().isEmpty()) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection conn = null;
                try {
                    URL url = new URL(webhook.trim());
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("POST");
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(10000);
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    String json = "{\"msgtype\":\"text\",\"text\":{\"content\":" + toJson(msg) + "}}";
                    OutputStream os = conn.getOutputStream();
                    os.write(json.getBytes("UTF-8"));
                    os.flush();
                    os.close();
                    Log.d("DepositMonitor", "push code=" + conn.getResponseCode());
                } catch (Exception e) {
                    Log.e("DepositMonitor", "push fail", e);
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
        }).start();
    }

    private static String toJson(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default: sb.append(c);
            }
        }
        return sb.append("\"").toString();
    }

    private static double parseDouble(String s, double def) {
        try {
            return Double.parseDouble(s);
        } catch (Exception e) {
            return def;
        }
    }

    @Override
    public void onDestroy() {
        if (handler != null && task != null) handler.removeCallbacks(task);
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }
}
