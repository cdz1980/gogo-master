package com.zcshou;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.MenuItem;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.net.URLConnection;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ProxyManagerActivity extends AppCompatActivity {

    private static final String PREFS_NAME = "proxy_settings";
    private static final String KEY_LAST_HOST = "last_host";
    private static final String KEY_LAST_PORT = "last_port";
    private static final String KEY_SAVED_PROXIES = "saved_proxies";

    private static final String[] PROXY_API_URLS = {
            "https://raw.githubusercontent.com/TheSpeedX/SOCKS-List/master/http.txt",
            "https://raw.githubusercontent.com/ShiftyTR/Proxy-List/master/http.txt",
            "https://raw.githubusercontent.com/hendrikbgr/Free-Proxy-Repository/master/http.txt",
            "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=5000&country=CN",
            "https://api.openproxylist.xyz/http.txt"
    };

    private static final int MAX_RETRY_ROUNDS = 3;
    private static final int RETRY_DELAY_MS = 2000;

    private TextView tvStatus;
    private EditText etHost, etPort;
    private ListView lvProxyList;
    private ArrayAdapter<String> mAdapter;
    private ArrayList<String> mProxyList = new ArrayList<>();

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private SharedPreferences mPrefs;
    private int mRetryRound = 0;
    private boolean mIsFetching = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_proxy_manager);

        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) actionBar.setDisplayHomeAsUpEnabled(true);

        mPrefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        tvStatus = findViewById(R.id.tv_status);
        com.google.android.material.textfield.TextInputLayout tilHost = findViewById(R.id.input_proxy_host);
        com.google.android.material.textfield.TextInputLayout tilPort = findViewById(R.id.input_proxy_port);
        etHost = tilHost.getEditText();
        etPort = tilPort.getEditText();
        lvProxyList = findViewById(R.id.lv_proxy_list);

        loadSavedProxies();

        mAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, mProxyList);
        lvProxyList.setAdapter(mAdapter);

        String lastHost = mPrefs.getString(KEY_LAST_HOST, "");
        String lastPort = mPrefs.getString(KEY_LAST_PORT, "8080");
        if (!lastHost.isEmpty()) {
            tvStatus.setText("当前代理: " + lastHost + ":" + lastPort);
        }

        findViewById(R.id.btn_add_manual).setOnClickListener(v -> addManualProxy());
        findViewById(R.id.btn_fetch_proxies).setOnClickListener(v -> startAutoFetch());
        findViewById(R.id.btn_set_proxy).setOnClickListener(v -> applyProxySetting());
        findViewById(R.id.btn_clear_proxy).setOnClickListener(v -> clearProxySetting());

        // 点击列表项显示详情
        lvProxyList.setOnItemClickListener((parent, view, position, id) -> {
            String proxy = mProxyList.get(position);
            showProxyMenu(proxy);
        });
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    // ==================== 一键自动获取 + 测试 + 设置 ====================
    private void startAutoFetch() {
        if (mIsFetching) {
            Toast.makeText(this, "正在获取中，请稍候...", Toast.LENGTH_SHORT).show();
            return;
        }
        mIsFetching = true;
        mRetryRound = 0;
        tvStatus.setText("状态: 正在获取代理列表...");
        Toast.makeText(this, "开始自动获取（失败会重试）", Toast.LENGTH_SHORT).show();
        doFetchRound();
    }

    private void doFetchRound() {
        mRetryRound++;
        mExecutor.execute(() -> {
            HashSet<String> allProxies = new HashSet<>();
            for (String apiUrl : PROXY_API_URLS) {
                try {
                    URL url = new URL(apiUrl);
                    URLConnection conn = url.openConnection();
                    conn.setConnectTimeout(5000);
                    conn.setReadTimeout(5000);
                    BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                    String line;
                    while ((line = br.readLine()) != null) {
                        line = line.trim();
                        if (!line.isEmpty() && line.contains(":") && !line.startsWith("{") && !line.startsWith("[")) {
                            allProxies.add(line);
                        }
                    }
                    br.close();
                } catch (Exception ignored) {}
            }

            final int count = allProxies.size();
            final int round = mRetryRound;
            mHandler.post(() -> {
                if (count > 0) {
                    // 获取成功 → 加入列表 + 自动测试
                    int added = 0;
                    for (String p : allProxies) {
                        if (!mProxyList.contains(p)) {
                            mProxyList.add(p);
                            added++;
                        }
                    }
                    mAdapter.notifyDataSetChanged();
                    saveProxies();
                    tvStatus.setText(String.format(Locale.CHINA, "状态: 获取到 %d 个代理（新增 %d 个），正在自动测试...", count, added));
                    Toast.makeText(this, "获取成功！正在自动测试可用性...", Toast.LENGTH_SHORT).show();
                    autoTestAll();
                } else if (round < MAX_RETRY_ROUNDS) {
                    // 获取失败 → 重试
                    tvStatus.setText(String.format(Locale.CHINA, "状态: 第 %d 轮获取失败，%d 秒后重试...", round, RETRY_DELAY_MS / 1000));
                    mHandler.postDelayed(this::doFetchRound, RETRY_DELAY_MS);
                } else {
                    // 全部失败
                    mIsFetching = false;
                    tvStatus.setText("状态: 所有源获取失败，请检查网络");
                    Toast.makeText(this, "获取失败，请检查网络或手动添加代理", Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    // ==================== 自动测试所有代理 ====================
    private void autoTestAll() {
        final int total = mProxyList.size();
        final boolean[] results = new boolean[total];

        mExecutor.execute(() -> {
            for (int i = 0; i < total; i++) {
                String proxy = mProxyList.get(i);
                String[] parts = proxy.split(":");
                if (parts.length == 2) {
                    try (Socket sock = new Socket()) {
                        sock.connect(new InetSocketAddress(parts[0], Integer.parseInt(parts[1])), 2000);
                        results[i] = true;
                    } catch (Exception ignored) {}
                }
                // 更新进度
                final int progress = i + 1;
                mHandler.post(() -> tvStatus.setText(
                        String.format(Locale.CHINA, "状态: 测试中 %d/%d", progress, total)));
            }

            // 测试完成，收集结果
            final ArrayList<String> workingList = new ArrayList<>();
            final ArrayList<String> failedList = new ArrayList<>();
            for (int i = 0; i < total; i++) {
                String label = (results[i] ? "✅ " : "❌ ") + mProxyList.get(i);
                if (results[i]) {
                    workingList.add(mProxyList.get(i));
                }
                failedList.add(label);
            }

            mHandler.post(() -> {
                // 更新列表显示（标记可用/不可用）
                mProxyList.clear();
                mProxyList.addAll(workingList);  // 可用的放前面
                mProxyList.addAll(failedList);   // 不可用的放后面（已标 ❌）
                mAdapter.notifyDataSetChanged();
                saveProxies();

                if (!workingList.isEmpty()) {
                    // 自动选用第一个可用代理
                    String first = workingList.get(0);
                    String[] hp = first.split(":");
                    etHost.setText(hp[0]);
                    etPort.setText(hp.length > 1 ? hp[1] : "8080");
                    tvStatus.setText(String.format(Locale.CHINA,
                            "✅ 找到 %d 个可用代理，自动选用 %s", workingList.size(), first));
                    Toast.makeText(this, "找到可用代理 " + first + "，正在自动设置...", Toast.LENGTH_LONG).show();

                    // 自动设置
                    autoApply(first);
                } else {
                    mIsFetching = false;
                    tvStatus.setText("❌ 所有代理都不可用，尝试重新获取...");
                    Toast.makeText(this, "所有代理都不可用，重新获取中...", Toast.LENGTH_SHORT).show();
                    mHandler.postDelayed(this::doFetchRound, 1000);
                }
            });
        });
    }

    // ==================== 自动设置代理 ====================
    private void autoApply(String proxy) {
        String[] parts = proxy.split(":");
        if (parts.length < 1) { mIsFetching = false; return; }
        final String host = parts[0];
        final String port = parts.length > 1 ? parts[1] : "8080";

        mExecutor.execute(() -> {
            try {
                Settings.Global.putString(getContentResolver(),
                        Settings.Global.HTTP_PROXY, host + ":" + port);
                mHandler.post(() -> {
                    mPrefs.edit().putString(KEY_LAST_HOST, host)
                            .putString(KEY_LAST_PORT, port).apply();
                    tvStatus.setText("当前代理: " + host + ":" + port + "（已自动设置）");
                    Toast.makeText(this, "代理已自动设置完成！", Toast.LENGTH_LONG).show();
                    mIsFetching = false;
                });
            } catch (Exception e) {
                mHandler.post(() -> {
                    // 自动设置失败，提示手动
                    mPrefs.edit().putString(KEY_LAST_HOST, host)
                            .putString(KEY_LAST_PORT, port).apply();
                    new AlertDialog.Builder(this)
                            .setTitle("需手动设置代理")
                            .setMessage("请在 WiFi 设置中填入：\n\n" +
                                    "主机名: " + host + "\n端口: " + port + "\n\n" +
                                    "设置 → WLAN → 当前 WiFi → 修改网络 → 代理选手动")
                            .setPositiveButton("已复制到剪贴板", (d, w) -> {
                                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                                cm.setPrimaryClip(ClipData.newPlainText("proxy", host + ":" + port));
                            })
                            .show();
                    tvStatus.setText("当前代理: " + host + ":" + port);
                    mIsFetching = false;
                });
            }
        });
    }

    // ==================== 手动添加 ====================
    private void addManualProxy() {
        String host = etHost.getText().toString().trim();
        String port = etPort.getText().toString().trim();
        if (host.isEmpty()) {
            Toast.makeText(this, "请输入 IP 地址", Toast.LENGTH_SHORT).show();
            return;
        }
        String proxy = host + ":" + port;
        if (!mProxyList.contains(proxy)) {
            mProxyList.add(0, proxy);
            mAdapter.notifyDataSetChanged();
            saveProxies();
        }
        applyProxySetting();
    }

    // ==================== 显示代理菜单（点击列表项） ====================
    private void showProxyMenu(String proxy) {
        String clean = proxy.replace("✅ ", "").replace("❌ ", "");
        String[] parts = clean.split(":");
        new AlertDialog.Builder(this)
                .setTitle(proxy)
                .setItems(new String[]{"测试连接", "选用此代理", "复制地址", "删除"}, (d, which) -> {
                    switch (which) {
                        case 0: testProxy(clean); break;
                        case 1:
                            if (parts.length >= 2) {
                                etHost.setText(parts[0]);
                                etPort.setText(parts[1]);
                                applyProxySetting();
                            }
                            break;
                        case 2:
                            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                                    .setPrimaryClip(ClipData.newPlainText("proxy", clean));
                            Toast.makeText(this, "已复制", Toast.LENGTH_SHORT).show();
                            break;
                        case 3:
                            mProxyList.remove(proxy);
                            mAdapter.notifyDataSetChanged();
                            saveProxies();
                            break;
                    }
                }).show();
    }

    // ==================== 测试单个代理 ====================
    private void testProxy(String proxy) {
        String[] parts = proxy.split(":");
        if (parts.length != 2) return;
        String host = parts[0];
        int port = Integer.parseInt(parts[1]);

        Toast.makeText(this, "测试 " + proxy + "...", Toast.LENGTH_SHORT).show();
        mExecutor.execute(() -> {
            boolean ok = false;
            try (Socket sock = new Socket()) {
                sock.connect(new InetSocketAddress(host, port), 3000);
                ok = true;
            } catch (Exception ignored) {}

            final boolean success = ok;
            mHandler.post(() -> {
                if (success) {
                    Toast.makeText(this, proxy + " ✅ 连接成功", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, proxy + " ❌ 连接失败", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    // ==================== 设置系统代理 ====================
    private void applyProxySetting() {
        String host = etHost.getText().toString().trim();
        String port = etPort.getText().toString().trim();
        if (host.isEmpty()) {
            host = mPrefs.getString(KEY_LAST_HOST, "");
            port = mPrefs.getString(KEY_LAST_PORT, "8080");
            if (host.isEmpty()) {
                Toast.makeText(this, "请先选择或输入代理地址", Toast.LENGTH_SHORT).show();
                return;
            }
        }

        final String finalHost = host;
        final String finalPort = port;
        mExecutor.execute(() -> {
            try {
                Settings.Global.putString(getContentResolver(),
                        Settings.Global.HTTP_PROXY, finalHost + ":" + finalPort);
                mHandler.post(() -> {
                    mPrefs.edit().putString(KEY_LAST_HOST, finalHost)
                            .putString(KEY_LAST_PORT, finalPort).apply();
                    tvStatus.setText("当前代理: " + finalHost + ":" + finalPort + "（已设置）");
                    Toast.makeText(this, "代理已设置", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                mHandler.post(() -> {
                    new AlertDialog.Builder(this)
                            .setTitle("自动设置失败")
                            .setMessage("请在 WiFi 设置中手动填入：\n\n主机名: " + finalHost + "\n端口: " + finalPort)
                            .setPositiveButton("知道了", null).show();
                    mPrefs.edit().putString(KEY_LAST_HOST, finalHost)
                            .putString(KEY_LAST_PORT, finalPort).apply();
                    tvStatus.setText("当前代理: " + finalHost + ":" + finalPort);
                });
            }
        });
    }

    // ==================== 清除代理 ====================
    private void clearProxySetting() {
        mExecutor.execute(() -> {
            try { Settings.Global.putString(getContentResolver(), Settings.Global.HTTP_PROXY, ""); } catch (Exception ignored) {}
        });
        mPrefs.edit().putString(KEY_LAST_HOST, "").putString(KEY_LAST_PORT, "").apply();
        tvStatus.setText("当前代理: 无");
        Toast.makeText(this, "代理已清除", Toast.LENGTH_SHORT).show();
    }

    // ==================== 保存/加载 ====================
    private void saveProxies() {
        HashSet<String> set = new HashSet<>(mProxyList);
        mPrefs.edit().putStringSet(KEY_SAVED_PROXIES, set).apply();
    }

    private void loadSavedProxies() {
        HashSet<String> saved = (HashSet<String>) mPrefs.getStringSet(KEY_SAVED_PROXIES, new HashSet<>());
        mProxyList.clear();
        mProxyList.addAll(saved);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mExecutor.shutdownNow();
    }
}
