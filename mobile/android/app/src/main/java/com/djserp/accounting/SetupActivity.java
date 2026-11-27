package com.djserp.accounting;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Asks once for the server address and checks it answers /api/v1/health before saving it. */
public class SetupActivity extends Activity {
    private EditText urlInput;
    private TextView message;
    private Button connect;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int pad = Ui.dp(this, 24);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(pad, Ui.dp(this, 56), pad, pad);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        column.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 72)));

        column.addView(text("DJ's ERP Accounting", 24, Ui.INK, true), spaced(20));
        column.addView(text("Enter the address of your Accounting server, for example "
                + "https://accounting.your-domain.com or http://192.168.1.10:3000 on the same Wi-Fi.", 15, Ui.MUTED, false), spaced(8));

        urlInput = new EditText(this);
        urlInput.setHint("https://accounting.your-domain.com");
        urlInput.setHintTextColor(0xFF52525B);
        urlInput.setTextColor(Ui.INK);
        urlInput.setSingleLine(true);
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setImeOptions(EditorInfo.IME_ACTION_GO);
        urlInput.setText(Server.get(this));
        urlInput.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        GradientDrawable box = new GradientDrawable();
        box.setColor(0xFF18181B);
        box.setStroke(Ui.dp(this, 1), 0xFF3F3F46);
        box.setCornerRadius(Ui.dp(this, 10));
        urlInput.setBackground(box);
        urlInput.setOnEditorActionListener((v, actionId, event) -> {
            check();
            return true;
        });
        column.addView(urlInput, spaced(24));

        connect = new Button(this);
        connect.setText("Connect");
        connect.setAllCaps(false);
        connect.setTextColor(0xFF111111);
        connect.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable gold = new GradientDrawable();
        gold.setColor(Ui.GOLD);
        gold.setCornerRadius(Ui.dp(this, 10));
        connect.setBackground(gold);
        connect.setOnClickListener(v -> check());
        column.addView(connect, spaced(16));

        message = text("", 14, 0xFFF87171, false);
        column.addView(message, spaced(14));

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.CANVAS);
        scroll.addView(column);
        Ui.padForSystemBars(scroll);
        setContentView(scroll);
    }

    private void check() {
        String url = Server.normalize(urlInput.getText().toString());
        if (url.isEmpty()) {
            message.setText("Enter a web address such as https://accounting.your-domain.com");
            return;
        }
        connect.setEnabled(false);
        connect.setText("Checking…");
        message.setText("");
        new Thread(() -> {
            String error = ping(url);
            runOnUiThread(() -> {
                connect.setEnabled(true);
                connect.setText("Connect");
                if (error != null) {
                    message.setText(error);
                    return;
                }
                Server.save(this, url);
                Intent open = new Intent(this, MainActivity.class);
                open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(open);
                finish();
            });
        }).start();
    }

    /** Returns null when the server is a working XianFires Accounting install, otherwise a readable reason. */
    private static String ping(String url) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url + "/api/v1/health").openConnection();
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);
            int status = connection.getResponseCode();
            if (status != 200) return "The server answered " + status + ". Check the address.";
            // InputStream.readAllBytes needs Android 13, so read in chunks.
            java.io.ByteArrayOutputStream body = new java.io.ByteArrayOutputStream();
            try (InputStream in = connection.getInputStream()) {
                byte[] chunk = new byte[4096];
                for (int n; (n = in.read(chunk)) > 0 && body.size() < 65536; ) body.write(chunk, 0, n);
            }
            return body.toString(StandardCharsets.UTF_8.name()).contains("\"ok\"")
                    ? null : "That address is not a DJ's ERP Accounting server.";
        } catch (Exception e) {
            return "Cannot reach the server: " + e.getMessage();
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private TextView text(String value, int sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setGravity(Gravity.START);
        return view;
    }

    private LinearLayout.LayoutParams spaced(int topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = Ui.dp(this, topDp);
        return params;
    }
}
