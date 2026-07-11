package com.shangban.gogogo;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class ProxyManagerActivity extends AppCompatActivity {

    // ==================== 常量 ====================
    private static final String PREFS_NAME = "proxy_settings";
    private static final String KEY_LAST_HOST = "last_host";
    private static final String KEY_LAST_PORT = "last_port";
    private static final String KEY_PROXY_DATA = "proxy_data";

    private static final int MAX_PROXIES = 200;
    private static final int MAX_RETRY_ROUNDS = 3;
    private static final int RETRY_DELAY_MS = 2000;
    private static final int TEST_TIMEOUT_MS = 3000;
    private static final int MAX_CONCURRENT_TESTS = 15;

    // ==================== 过滤模式 ====================
    private enum FilterMode { ALL, CHINA, CHENGDU, PROVINCE_CITY }

    // ==================== 视图组件 ====================
    private TextView tvStatus, tvProxyCount;
    private EditText etHost, etPort;
    private ListView lvProxyList;
    private CheckBox cbShowFailed;
    private View btnFilterAll, btnFilterChina, btnFilterChengdu, btnFilterProvince;

    // ==================== 数据 ====================
    private final ArrayList<ProxyEntry> mAllProxies = new ArrayList<>();
    private final ArrayList<ProxyEntry> mFilteredProxies = new ArrayList<>();
    private ProxyAdapter mAdapter;

    // ==================== 状态 ====================
    private FilterMode mCurrentFilter = FilterMode.ALL;
    private String mFilterProvince = null;
    private String mFilterCity = null;
    private boolean mShowFailed = true;

    // ==================== 异步 ====================
    private final ExecutorService mFetchExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService mTestExecutor = Executors.newFixedThreadPool(MAX_CONCURRENT_TESTS);
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private SharedPreferences mPrefs;
    private int mRetryRound = 0;
    private boolean mIsFetching = false;
    private volatile boolean mIsTesting = false;

    // ==================== Lifecycle ====================
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_proxy_manager);

        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) actionBar.setDisplayHomeAsUpEnabled(true);

        mPrefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        initViews();
        loadData();
        applyFilter();

        String lastHost = mPrefs.getString(KEY_LAST_HOST, "");
        String lastPort = mPrefs.getString(KEY_LAST_PORT, "8080");
        if (!lastHost.isEmpty()) {
            etHost.setText(lastHost);
            etPort.setText(lastPort);
            tvStatus.setText("当前代理: " + lastHost + ":" + lastPort);
        }
    }

    private void initViews() {
        tvStatus = findViewById(R.id.tv_status);
        tvProxyCount = findViewById(R.id.tv_proxy_count);
        com.google.android.material.textfield.TextInputLayout tilHost = findViewById(R.id.input_proxy_host);
        com.google.android.material.textfield.TextInputLayout tilPort = findViewById(R.id.input_proxy_port);
        if (tilHost != null) etHost = tilHost.getEditText();
        if (tilPort != null) etPort = tilPort.getEditText();
        lvProxyList = findViewById(R.id.lv_proxy_list);
        cbShowFailed = findViewById(R.id.cb_show_failed);

        btnFilterAll = findViewById(R.id.btn_filter_all);
        btnFilterChina = findViewById(R.id.btn_filter_china);
        btnFilterChengdu = findViewById(R.id.btn_filter_chengdu);
        btnFilterProvince = findViewById(R.id.btn_filter_province);

        mAdapter = new ProxyAdapter();
        lvProxyList.setAdapter(mAdapter);

        findViewById(R.id.btn_add_manual).setOnClickListener(v -> addManualProxy());
        findViewById(R.id.btn_fetch_proxies).setOnClickListener(v -> startAutoFetch());
        findViewById(R.id.btn_test_new_failed).setOnClickListener(v -> testNewAndFailed());
        findViewById(R.id.btn_test_all).setOnClickListener(v -> testAllProxies());
        findViewById(R.id.btn_stop_test).setOnClickListener(v -> stopTesting());

        btnFilterAll.setOnClickListener(v -> { mCurrentFilter = FilterMode.ALL; mFilterProvince = null; mFilterCity = null; updateFilterButtons(); applyFilter(); });
        btnFilterChina.setOnClickListener(v -> { mCurrentFilter = FilterMode.CHINA; mFilterProvince = null; mFilterCity = null; updateFilterButtons(); applyFilter(); });
        btnFilterChengdu.setOnClickListener(v -> { mCurrentFilter = FilterMode.CHENGDU; mFilterProvince = null; mFilterCity = null; updateFilterButtons(); applyFilter(); });
        btnFilterProvince.setOnClickListener(v -> showProvincePicker());

        if (cbShowFailed != null) {
            cbShowFailed.setChecked(true);
            cbShowFailed.setOnCheckedChangeListener((b, checked) -> { mShowFailed = checked; applyFilter(); });
        }

        lvProxyList.setOnItemClickListener((parent, view, position, id) -> {
            if (position < mFilteredProxies.size()) {
                showProxyMenu(mFilteredProxies.get(position));
            }
        });
    }

    // ==================== 数据持久化 ====================
    private void saveData() {
        Gson gson = new Gson();
        mPrefs.edit().putString(KEY_PROXY_DATA, gson.toJson(mAllProxies)).apply();
    }

    private void loadData() {
        String json = mPrefs.getString(KEY_PROXY_DATA, "");
        if (!json.isEmpty()) {
            try {
                Type type = new TypeToken<ArrayList<ProxyEntry>>(){}.getType();
                ArrayList<ProxyEntry> list = new Gson().fromJson(json, type);
                mAllProxies.clear();
                if (list != null) mAllProxies.addAll(list);
            } catch (Exception ignored) {}
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    // ==================== 过滤系统 ====================
    private void updateFilterButtons() {
        btnFilterAll.setAlpha(mCurrentFilter == FilterMode.ALL ? 1.0f : 0.5f);
        btnFilterChina.setAlpha(mCurrentFilter == FilterMode.CHINA ? 1.0f : 0.5f);
        btnFilterChengdu.setAlpha(mCurrentFilter == FilterMode.CHENGDU ? 1.0f : 0.5f);
        btnFilterProvince.setAlpha(mCurrentFilter == FilterMode.PROVINCE_CITY ? 1.0f : 0.5f);

        if (mCurrentFilter == FilterMode.PROVINCE_CITY && mFilterProvince != null) {
            String label = mFilterCity != null ? mFilterCity : mFilterProvince;
            if (label.length() > 4) label = label.substring(0, 4) + "…";
            ((android.widget.Button) btnFilterProvince).setText(label);
        } else {
            ((android.widget.Button) btnFilterProvince).setText("省份▼");
        }
    }

    private void applyFilter() {
        mFilteredProxies.clear();
        for (ProxyEntry entry : mAllProxies) {
            if (!mShowFailed && entry.tested && !entry.working) continue;

            boolean match = false;
            switch (mCurrentFilter) {
                case ALL: match = true; break;
                case CHINA: match = entry.isChina(); break;
                case CHENGDU: match = entry.isChengdu(); break;
                case PROVINCE_CITY:
                    if (entry.isChina()) {
                        if (mFilterCity != null) match = mFilterCity.equals(entry.city);
                        else if (mFilterProvince != null) match = mFilterProvince.equals(entry.province);
                        else match = true;
                    }
                    break;
            }
            if (match) mFilteredProxies.add(entry);
        }
        mAdapter.notifyDataSetChanged();
        updateCountDisplay();
    }

    private void updateCountDisplay() {
        tvProxyCount.setText(String.format(Locale.CHINA, "共 %d 个 | 显示 %d 个", mAllProxies.size(), mFilteredProxies.size()));
    }

    private void showProvincePicker() {
        HashSet<String> provinces = new HashSet<>();
        for (ProxyEntry e : mAllProxies) {
            if (e.isChina() && e.province != null && !e.province.isEmpty())
                provinces.add(e.province);
        }
        if (provinces.isEmpty()) {
            Toast.makeText(this, "暂无省份数据", Toast.LENGTH_SHORT).show();
            return;
        }

        ArrayList<String> list = new ArrayList<>(provinces);
        list.sort(String::compareTo);
        list.add(0, "全部中国");
        String[] items = list.toArray(new String[0]);

        new AlertDialog.Builder(this)
                .setTitle("选择省份")
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        mCurrentFilter = FilterMode.CHINA;
                        mFilterProvince = null;
                        mFilterCity = null;
                    } else {
                        mCurrentFilter = FilterMode.PROVINCE_CITY;
                        mFilterProvince = items[which];
                        mFilterCity = null;
                        showCityPicker(items[which]);
                        return;
                    }
                    updateFilterButtons();
                    applyFilter();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showCityPicker(String province) {
        HashSet<String> cities = new HashSet<>();
        for (ProxyEntry e : mAllProxies) {
            if (province.equals(e.province) && e.city != null && !e.city.isEmpty())
                cities.add(e.city);
        }
        if (cities.isEmpty()) {
            updateFilterButtons();
            applyFilter();
            return;
        }

        ArrayList<String> list = new ArrayList<>(cities);
        list.sort(String::compareTo);
        list.add(0, "全部 " + province);
        String[] items = list.toArray(new String[0]);

        new AlertDialog.Builder(this)
                .setTitle("选择城市")
                .setItems(items, (d, which) -> {
                    if (which == 0) mFilterCity = null;
                    else mFilterCity = items[which];
                    updateFilterButtons();
                    applyFilter();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ==================== 获取代理（按源分批显示进度，使用 ProxyFetcher） ====================
    private void startAutoFetch() {
        if (mIsFetching) { Toast.makeText(this, "正在获取中...", Toast.LENGTH_SHORT).show(); return; }
        if (mIsTesting) mIsTesting = false;
        mIsFetching = true;
        mRetryRound = 0;
        tvStatus.setText("状态: 获取代理 0/5...");
        doFetchSource(0, new HashSet<>());
    }

    private void doFetchSource(final int sourceIndex, final HashSet<String> allProxies) {
        if (sourceIndex >= ProxyFetcher.API_URLS.length) {
            handleFetchResult(allProxies);
            return;
        }

        final int cur = sourceIndex + 1;
        tvStatus.setText(String.format(Locale.CHINA, "状态: 获取代理 %d/5...", cur));

        mFetchExecutor.execute(() -> {
            HashSet<String> fetched = ProxyFetcher.fetchFromSource(sourceIndex);
            allProxies.addAll(fetched);
            mHandler.post(() -> doFetchSource(sourceIndex + 1, allProxies));
        });
    }

    private void handleFetchResult(HashSet<String> allProxies) {
        final int count = allProxies.size();

        if (count > 0) {
            HashSet<String> existing = new HashSet<>();
            for (ProxyEntry e : mAllProxies) existing.add(e.getAddress());

            ArrayList<ProxyEntry> newEntries = new ArrayList<>();
            int slot = MAX_PROXIES - mAllProxies.size();
            for (String p : allProxies) {
                if (slot <= 0) break;
                if (!existing.contains(p)) {
                    String[] parts = p.split(":");
                    try {
                        ProxyEntry entry = new ProxyEntry(parts[0], Integer.parseInt(parts[1]));
                        newEntries.add(entry);
                        mAllProxies.add(entry);
                        slot--;
                    } catch (NumberFormatException ignored) {}
                }
            }

            saveData();
            applyFilter();
            tvStatus.setText(String.format(Locale.CHINA,
                    "获取到 %d 个（新增 %d 个），正在查归属地...", count, newEntries.size()));

            if (!newEntries.isEmpty()) {
                doGeoFilter(newEntries, 0, () -> {
                    applyFilter();
                    tvStatus.setText(String.format(Locale.CHINA,
                            "归属地查完，共 %d 个代理", mAllProxies.size()));
                });
            } else {
                mIsFetching = false;
            }
        } else if (mRetryRound < MAX_RETRY_ROUNDS) {
            mRetryRound++;
            tvStatus.setText(String.format(Locale.CHINA, "第 %d 轮重试...", mRetryRound));
            mHandler.postDelayed(() -> doFetchSource(0, new HashSet<>()), RETRY_DELAY_MS);
        } else {
            mIsFetching = false;
            tvStatus.setText("所有源获取失败，请检查网络");
            Toast.makeText(this, "获取失败，请检查网络", Toast.LENGTH_LONG).show();
        }
    }

    // ==================== 归属地查询（每10个一批，带进度） ====================
    private void doGeoFilter(List<ProxyEntry> entries, int batchIndex, Runnable onDone) {
        if (entries.isEmpty() || batchIndex * 10 >= entries.size()) {
            mIsFetching = false; if (onDone != null) mHandler.post(onDone); return;
        }

        int start = batchIndex * 10;
        int end = Math.min(start + 10, entries.size());
        final List<ProxyEntry> batch = entries.subList(start, end);
        final int totalBatches = (entries.size() + 9) / 10;
        final int cur = batchIndex + 1;

        mHandler.post(() -> tvStatus.setText(String.format(Locale.CHINA,
                "状态: 查归属地 %d/%d 批...", cur, totalBatches)));

        mFetchExecutor.execute(() -> {
            ArrayList<String> ipList = new ArrayList<>();
            for (ProxyEntry e : batch) ipList.add(e.ip);

            HashMap<String, GeoHelper.GeoInfo> geoMap = new HashMap<>();
            try {
                geoMap = batchQueryGeo(ipList);
            } catch (Exception ignored) {}

            if (geoMap.isEmpty()) {
                for (String ip : ipList) {
                    try {
                        GeoHelper.GeoInfo info = singleQueryGeo(ip);
                        if (info != null) geoMap.put(ip, info);
                    } catch (Exception ignored) {}
                }
            }

            for (ProxyEntry e : batch) {
                GeoHelper.GeoInfo info = geoMap.get(e.ip);
                if (info != null) {
                    e.country = info.country;
                    e.countryCode = info.countryCode;
                    e.province = info.regionName;
                    e.city = info.city;
                }
            }

            mHandler.post(() -> {
                saveData();
                applyFilter();
                doGeoFilter(entries, batchIndex + 1, onDone);
            });
        });
    }

    // 地理查询委托给 GeoHelper 工具类
    private HashMap<String, GeoHelper.GeoInfo> batchQueryGeo(List<String> ipList) throws Exception {
        return GeoHelper.batchQuery(ipList);
    }

    private GeoHelper.GeoInfo singleQueryGeo(String ip) throws Exception {
        return GeoHelper.singleQuery(ip);
    }
    private void testNewAndFailed() {
        if (mIsTesting) { Toast.makeText(this, "正在测试中", Toast.LENGTH_SHORT).show(); return; }
        ArrayList<ProxyEntry> toTest = new ArrayList<>();
        for (ProxyEntry e : mAllProxies) {
            if (!e.tested || !e.working) toTest.add(e);
        }
        if (toTest.isEmpty()) { Toast.makeText(this, "没有需要测试的代理", Toast.LENGTH_SHORT).show(); return; }
        startTesting(toTest, "测试新增");
    }

    private void testAllProxies() {
        if (mIsTesting) { Toast.makeText(this, "正在测试中", Toast.LENGTH_SHORT).show(); return; }
        if (mAllProxies.isEmpty()) { Toast.makeText(this, "代理列表为空", Toast.LENGTH_SHORT).show(); return; }
        for (ProxyEntry e : mAllProxies) { e.tested = false; e.working = false; }
        startTesting(new ArrayList<>(mAllProxies), "测试全部");
    }

    private void startTesting(ArrayList<ProxyEntry> toTest, String label) {
        mIsTesting = true;
        final int total = toTest.size();
        final AtomicInteger completed = new AtomicInteger(0);
        final AtomicInteger workingCount = new AtomicInteger(0);

        tvStatus.setText(String.format(Locale.CHINA, "%s: 0/%d", label, total));

        for (ProxyEntry entry : toTest) {
            mTestExecutor.execute(() -> {
                if (!mIsTesting) return;
                boolean ok = false;
                try (Socket sock = new Socket()) {
                    sock.connect(new InetSocketAddress(entry.ip, entry.port), TEST_TIMEOUT_MS);
                    ok = true;
                } catch (Exception ignored) {}

                final boolean success = ok;
                mHandler.post(() -> {
                    if (!mIsTesting) return;
                    entry.tested = true;
                    entry.working = success;
                    int done = completed.incrementAndGet();
                    if (success) workingCount.incrementAndGet();
                    applyFilter();
                    tvStatus.setText(String.format(Locale.CHINA,
                            "%s: %d/%d（可用: %d）", label, done, total, workingCount.get()));
                    if (done >= total) onTestingDone(workingCount.get());
                });
            });
        }
    }

    private void onTestingDone(int workingCount) {
        mIsTesting = false;
        saveData();
        applyFilter();
        Toast.makeText(this, "测试完成，" + workingCount + " 个可用", Toast.LENGTH_LONG).show();
        for (ProxyEntry e : mAllProxies) {
            if (e.tested && e.working) {
                etHost.setText(e.ip);
                etPort.setText(String.valueOf(e.port));
                tvStatus.setText("当前代理: " + e.getAddress());
                autoApply(e.getAddress());
                return;
            }
        }
    }

    private void stopTesting() {
        if (!mIsTesting) { Toast.makeText(this, "当前没有测试", Toast.LENGTH_SHORT).show(); return; }
        mIsTesting = false;
        mIsFetching = false;
        int wc = 0, tc = 0;
        for (ProxyEntry e : mAllProxies) { if (e.tested) { tc++; if (e.working) wc++; } }
        tvStatus.setText(String.format(Locale.CHINA, "已停止（已测 %d 个，可用 %d 个）", tc, wc));
        Toast.makeText(this, "已停止测试", Toast.LENGTH_SHORT).show();
    }

    // ==================== 手动添加 ====================
    private void addManualProxy() {
        String host = etHost.getText().toString().trim();
        String portStr = etPort.getText().toString().trim();
        if (host.isEmpty()) { Toast.makeText(this, "请输入 IP 地址", Toast.LENGTH_SHORT).show(); return; }
        int port = 8080;
        try { port = Integer.parseInt(portStr); } catch (NumberFormatException ignored) {}
        ProxyEntry entry = new ProxyEntry(host, port);
        if (!mAllProxies.contains(entry)) {
            mAllProxies.add(0, entry);
            saveData();
            applyFilter();
        }
        applyProxySetting();
    }

    // ==================== 代理菜单 ====================
    private void showProxyMenu(ProxyEntry entry) {
        new AlertDialog.Builder(this)
                .setTitle(entry.getAddress())
                .setMessage("归属地: " + entry.getGeoText() + "\n状态: " + entry.getStatusSymbol())
                .setItems(new String[]{"测试连接", "查询归属地", "添加到系统代理", "复制地址", "删除"}, (d, which) -> {
                    switch (which) {
                        case 0: testSingle(entry); break;
                        case 1:
                            // 查询单个归属地
                            querySingleGeoAndUpdate(entry);
                            break;
                        case 2:
                            etHost.setText(entry.ip);
                            etPort.setText(String.valueOf(entry.port));
                            applyProxySetting();
                            break;
                        case 3:
                            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                                    .setPrimaryClip(ClipData.newPlainText("proxy", entry.getAddress()));
                            Toast.makeText(this, "已复制", Toast.LENGTH_SHORT).show();
                            break;
                        case 4:
                            mAllProxies.remove(entry);
                            saveData();
                            applyFilter();
                            break;
                    }
                }).show();
    }

    private void querySingleGeoAndUpdate(ProxyEntry entry) {
        Toast.makeText(this, "查询 " + entry.ip + " 归属地...", Toast.LENGTH_SHORT).show();
        mFetchExecutor.execute(() -> {
            try {
                GeoHelper.GeoInfo info = singleQueryGeo(entry.ip);
                if (info != null) {
                    entry.country = info.country;
                    entry.countryCode = info.countryCode;
                    entry.province = info.regionName;
                    entry.city = info.city;
                    mHandler.post(() -> {
                        saveData();
                        applyFilter();
                        Toast.makeText(this, "归属地: " + entry.getGeoText(), Toast.LENGTH_LONG).show();
                    });
                } else {
                    mHandler.post(() -> Toast.makeText(this, "查询失败", Toast.LENGTH_SHORT).show());
                }
            } catch (Exception e) {
                mHandler.post(() -> Toast.makeText(this, "查询失败: " + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void testSingle(ProxyEntry entry) {
        Toast.makeText(this, "测试 " + entry.getAddress() + "...", Toast.LENGTH_SHORT).show();
        mTestExecutor.execute(() -> {
            boolean ok = false;
            try (Socket sock = new Socket()) {
                sock.connect(new InetSocketAddress(entry.ip, entry.port), 3000);
                ok = true;
            } catch (Exception ignored) {}
            final boolean success = ok;
            mHandler.post(() -> {
                entry.tested = true;
                entry.working = success;
                saveData();
                applyFilter();
                Toast.makeText(this, entry.getAddress() + (success ? " ✅ 成功" : " ❌ 失败"), Toast.LENGTH_SHORT).show();
            });
        });
    }

    // ==================== 设置系统代理 ====================
    private void applyProxySetting() {
        String host = etHost.getText().toString().trim();
        String portStr = etPort.getText().toString().trim();
        if (host.isEmpty()) {
            host = mPrefs.getString(KEY_LAST_HOST, "");
            portStr = mPrefs.getString(KEY_LAST_PORT, "8080");
            if (host.isEmpty()) { Toast.makeText(this, "请先输入代理地址", Toast.LENGTH_SHORT).show(); return; }
        }
        final String finalHost = host;
        final String finalPort = portStr;
        mFetchExecutor.execute(() -> {
            try {
                Settings.Global.putString(getContentResolver(), Settings.Global.HTTP_PROXY, finalHost + ":" + finalPort);
                mHandler.post(() -> {
                    mPrefs.edit().putString(KEY_LAST_HOST, finalHost).putString(KEY_LAST_PORT, finalPort).apply();
                    tvStatus.setText("当前代理: " + finalHost + ":" + finalPort + "（已设置）");
                    Toast.makeText(this, "代理已设置", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                mHandler.post(() -> {
                    new AlertDialog.Builder(this)
                            .setTitle("自动设置失败")
                            .setMessage("请在 WiFi 设置中手动填入：\n\n主机名: " + finalHost + "\n端口: " + finalPort)
                            .setPositiveButton("知道了", null).show();
                    mPrefs.edit().putString(KEY_LAST_HOST, finalHost).putString(KEY_LAST_PORT, finalPort).apply();
                    tvStatus.setText("当前代理: " + finalHost + ":" + finalPort);
                });
            }
        });
    }

    private void autoApply(String proxy) {
        String[] parts = proxy.split(":");
        if (parts.length < 1) return;
        final String host = parts[0];
        final String port = parts.length > 1 ? parts[1] : "8080";
        mFetchExecutor.execute(() -> {
            try {
                Settings.Global.putString(getContentResolver(), Settings.Global.HTTP_PROXY, host + ":" + port);
                mHandler.post(() -> {
                    mPrefs.edit().putString(KEY_LAST_HOST, host).putString(KEY_LAST_PORT, port).apply();
                    tvStatus.setText("当前代理: " + host + ":" + port + "（已自动设置）");
                    Toast.makeText(this, "代理已自动设置完成！", Toast.LENGTH_LONG).show();
                });
            } catch (Exception e) {
                mHandler.post(() -> {
                    mPrefs.edit().putString(KEY_LAST_HOST, host).putString(KEY_LAST_PORT, port).apply();
                    new AlertDialog.Builder(this)
                            .setTitle("需手动设置代理")
                            .setMessage("请在 WiFi 设置中填入：\n\n主机名: " + host + "\n端口: " + port)
                            .setPositiveButton("已复制到剪贴板", (d, w) -> {
                                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                                cm.setPrimaryClip(ClipData.newPlainText("proxy", host + ":" + port));
                            }).show();
                    tvStatus.setText("当前代理: " + host + ":" + port);
                });
            }
        });
    }

    private void clearProxySetting() {
        mFetchExecutor.execute(() -> {
            try { Settings.Global.putString(getContentResolver(), Settings.Global.HTTP_PROXY, ""); } catch (Exception ignored) {}
        });
        mPrefs.edit().putString(KEY_LAST_HOST, "").putString(KEY_LAST_PORT, "").apply();
        tvStatus.setText("当前代理: 无");
        Toast.makeText(this, "代理已清除", Toast.LENGTH_SHORT).show();
    }

    // ==================== 自定义适配器 ====================
    private class ProxyAdapter extends BaseAdapter {
        @Override
        public int getCount() { return mFilteredProxies.size(); }
        @Override
        public Object getItem(int pos) { return mFilteredProxies.get(pos); }
        @Override
        public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            ViewHolder holder;
            if (convertView == null) {
                convertView = getLayoutInflater().inflate(R.layout.item_proxy, parent, false);
                holder = new ViewHolder();
                holder.tvIcon = convertView.findViewById(R.id.tv_status_icon);
                holder.tvAddress = convertView.findViewById(R.id.tv_proxy_address);
                holder.tvGeo = convertView.findViewById(R.id.tv_proxy_geo);
                convertView.setTag(holder);
            } else {
                holder = (ViewHolder) convertView.getTag();
            }

            ProxyEntry entry = mFilteredProxies.get(pos);
            holder.tvIcon.setText(entry.getStatusSymbol());
            holder.tvAddress.setText(entry.getAddress());
            holder.tvGeo.setText(entry.getGeoText());

            if (entry.tested) {
                holder.tvAddress.setTextColor(entry.working ? 0xFF2E7D32 : 0xFFC62828);
            } else {
                holder.tvAddress.setTextColor(0xFF333333);
            }
            return convertView;
        }

        class ViewHolder {
            TextView tvIcon, tvAddress, tvGeo;
        }
    }


    @Override
    protected void onDestroy() {
        super.onDestroy();
        mIsTesting = false;
        mTestExecutor.shutdownNow();
        mFetchExecutor.shutdownNow();
    }
}
