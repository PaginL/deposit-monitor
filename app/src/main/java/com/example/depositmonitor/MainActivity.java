package com.example.depositmonitor;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private EditText edtThreshold;
    private EditText edtWebhook;
    private TextView tvStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        edtThreshold = findViewById(R.id.edtThreshold);
        edtWebhook = findViewById(R.id.edtWebhook);
        tvStatus = findViewById(R.id.tvStatus);

        SharedPreferences sp = getSharedPreferences("cfg", MODE_PRIVATE);
        edtThreshold.setText(sp.getString("threshold", "1.7305"));
        edtWebhook.setText(sp.getString("webhook",
                "https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=bd004daa-38a8-4ed4-8b88-b781ab4612cc"));

        findViewById(R.id.btnSave).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String th = edtThreshold.getText().toString().trim();
                String wh = edtWebhook.getText().toString().trim();
                getSharedPreferences("cfg", MODE_PRIVATE).edit()
                        .putString("threshold", th)
                        .putString("webhook", wh)
                        .apply();
                MonitorService.threshold = parseDouble(th, 1.7305);
                MonitorService.webhook = wh;
                Toast.makeText(MainActivity.this, "已保存", Toast.LENGTH_SHORT).show();
            }
        });

        findViewById(R.id.btnAccess).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                startActivity(intent);
            }
        });

        updateStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    private void updateStatus() {
        boolean on = isServiceEnabled(this);
        tvStatus.setText(on ? "状态：无障碍服务已开启，正在监控" : "状态：未开启，请点下方按钮开启无障碍服务");
    }

    public static boolean isServiceEnabled(Context context) {
        String enabled = Settings.Secure.getString(
                context.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (TextUtils.isEmpty(enabled)) return false;
        String shortName = context.getPackageName() + "/.MonitorService";
        String fullName = context.getPackageName() + "/" + MonitorService.class.getName();
        return enabled.contains(shortName) || enabled.contains(fullName);
    }

    private static double parseDouble(String s, double def) {
        try { return Double.parseDouble(s); } catch (Exception e) { return def; }
    }
}
