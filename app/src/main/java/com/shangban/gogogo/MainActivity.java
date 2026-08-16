package com.shangban.gogogo;



import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;




import android.os.Build;//我添加的
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;

import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.method.LinkMovementMethod;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.SimpleAdapter;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SearchView;
import androidx.appcompat.widget.Toolbar;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.preference.PreferenceManager;

import com.baidu.location.BDAbstractLocationListener;
import com.baidu.location.BDLocation;
import com.baidu.location.LocationClient;
import com.baidu.location.LocationClientOption;

import com.baidu.mapapi.map.BaiduMap;
import com.baidu.mapapi.map.BitmapDescriptor;
import com.baidu.mapapi.map.BitmapDescriptorFactory;
import com.baidu.mapapi.map.InfoWindow;
import com.baidu.mapapi.map.MapPoi;
import com.baidu.mapapi.map.MapStatus;
import com.baidu.mapapi.map.MapStatusUpdate;
import com.baidu.mapapi.map.MapStatusUpdateFactory;
import com.baidu.mapapi.map.MapView;
import com.baidu.mapapi.map.MarkerOptions;
import com.baidu.mapapi.map.MyLocationConfiguration;
import com.baidu.mapapi.map.MyLocationData;
import com.baidu.mapapi.model.LatLng;
import com.baidu.mapapi.search.core.PoiInfo;
import com.baidu.mapapi.search.core.SearchResult;
import com.baidu.mapapi.search.geocode.GeoCodeResult;
import com.baidu.mapapi.search.geocode.GeoCoder;
import com.baidu.mapapi.search.geocode.OnGetGeoCoderResultListener;
import com.baidu.mapapi.search.geocode.ReverseGeoCodeOption;
import com.baidu.mapapi.search.geocode.ReverseGeoCodeResult;
import com.baidu.mapapi.search.sug.SuggestionResult;
import com.baidu.mapapi.search.sug.SuggestionSearch;
import com.baidu.mapapi.search.sug.SuggestionSearchOption;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.navigation.NavigationView;
import com.google.android.material.snackbar.Snackbar;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.shangban.gogogo.service.ServiceGo;
import com.shangban.gogogo.database.DataBaseHistoryLocation;
import com.shangban.gogogo.database.DataBaseHistorySearch;
import com.shangban.gogogo.utils.GoUtils;
import com.shangban.gogogo.utils.MapUtils;

import com.elvishew.xlog.XLog;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Response;
import okhttp3.ResponseBody;


public class MainActivity extends BaseActivity {

    private EditText etSearch;

    private String address = "东城印象C区";
    private String city = "成都市";
    // 锁定定位：开启后模拟位置固定为 LOCKED_LONGITUDE/LOCKED_LATITUDE（东城印象C区·成都市），默认开启
    public static boolean sLocationLocked = true;
    public static final double LOCKED_LONGITUDE = 104.12523511357;
    public static final double LOCKED_LATITUDE = 30.67837095381;
    /* 对外 */
    public static final String LAT_MSG_ID = "LAT_VALUE";
    public static final String LNG_MSG_ID = "LNG_VALUE";
    public static final String ALT_MSG_ID = "ALT_VALUE";

    public static final String POI_NAME = "POI_NAME";
    public static final String POI_ADDRESS = "POI_ADDRESS";
    public static final String POI_LONGITUDE = "POI_LONGITUDE";
    public static final String POI_LATITUDE = "POI_LATITUDE";

    public static final String ACTION_STOP_MOCK_LOCATION = "com.shangban.gogogo.gogogo.STOP_MOCK_LOCATION";
    public static final String ACTION_START_MOCK_LOCATION = "com.shangban.gogogo.gogogo.START_MOCK_LOCATION";

    // 以下为提取的命名常量（消除魔法数字）
    private static final int PERMISSION_REQUEST_STORAGE = 100;
    private static final int LOCATION_SCAN_INTERVAL_MS = 1000;
    private static final float MAP_ZOOM_LEVEL = 18.0f;
    private static final int JPEG_QUALITY = 100;
    private static final String IMAGE_MIME_TYPE = "image/jpeg";

    private OkHttpClient mOkHttpClient;
    private SharedPreferences sharedPreferences;

    /*============================== NavigationView 相关 ==============================*/
    private NavigationView mNavigationView;
    private CheckBox mPtlCheckBox;
    private final JSONObject mReg = new JSONObject();
    /*============================== 主界面地图 相关 ==============================*/
    /************** 地图 *****************/
    public final static BitmapDescriptor mMapIndicator = BitmapDescriptorFactory.fromResource(R.drawable.icon_gcoding);
    public static String mCurrentCity = null;
    private MapView mMapView;
    static BaiduMap mBaiduMap = null;
    static LatLng mMarkLatLngMap = new LatLng(36.547743718042415, 117.07018449827267); // 当前标记的地图点
    private static String mMarkName = null;
    // 用户设置的定位位置的城市（搜索/逆编码时记录，用于水印）
    private static String mMarkCity = "成都市";
    // 模拟定位生效的坐标（点击模拟定位按钮后定格，作为最终依据）
    private static LatLng mMockLatLng = null;
    // 模拟定位生效的地址名称与城市（启动模拟定位时定格）
    private static String mMockName = null;
    private static String mMockCity = "成都市";
    // 模拟定位是否运行中
    private static boolean mMockActive = false;
    private GeoCoder mGeoCoder;
    private SensorController mSensorController;
    /************** 定位 *****************/
    private LocationClient mLocClient = null;
    private double mCurrentLat = 0.0;       // 当前位置的百度纬度
    private double mCurrentLon = 0.0;       // 当前位置的百度经度
    private boolean isFirstLoc = true; // 是否首次定位
    private LocationController mLocationController;
    /*============================== 历史记录 相关 ==============================*/
    private SQLiteDatabase mLocationHistoryDB;
    private SQLiteDatabase mSearchHistoryDB;
    /*============================== SearchView 相关 ==============================*/
    private SearchView searchView;
    private ListView mSearchList;
    private LinearLayout mSearchLayout;
    private ListView mSearchHistoryList;
    private LinearLayout mHistoryLayout;
    private MenuItem searchItem;
    private SuggestionSearch mSuggestionSearch;
    /*============================== 广播接收器 相关 ==============================*/
    private BroadcastReceiver mStopMockRcv;
    private ImageWatermarkHelper mWatermarkHelper;
    private final ActivityResultLauncher<Intent> imagePickerLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    Intent data = result.getData();
                    if (data == null) return;

                    // 处理多选结果
                    if (data.getClipData() != null) { // API 18+ 多选方式
                        ClipData clipData = data.getClipData();
                        for (int i = 0; i < clipData.getItemCount(); i++) {
                            Uri uri = clipData.getItemAt(i).getUri();
                            handleSelectedImage(uri);
                        }
                    } else if (data.getData() != null) { // 单选情况
                        Uri uri = data.getData();
                        handleSelectedImage(uri);
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        etSearch = findViewById(R.id.etSearch);

        // 添加文本监听器
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                // 实时更新firstPoiName（去除首尾空格）
                address = s.toString().trim();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        DrawerLayout drawer = findViewById(R.id.drawer_layout);
        ActionBarDrawerToggle toggle = new ActionBarDrawerToggle(
                this, drawer, toolbar, R.string.nav_drawer_open, R.string.nav_drawer_close);
        drawer.addDrawerListener(toggle);
        toggle.syncState();

        XLog.i("MainActivity: onCreate");

        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this);
        mOkHttpClient = new OkHttpClient();

        initNavigationView();

        initMap();

        initMapLocation();

        initMapButton();

        mLocationController = new LocationController(this);
        mWatermarkHelper = new ImageWatermarkHelper(this);
        // faBtnStart 点击由 LocationController 处理
        findViewById(R.id.faBtnStart).setOnClickListener(v -> mLocationController.onClick(v));

        // 监听模拟定位启停，定格"模拟定位生效坐标"
        mLocationController.setCallback(new LocationController.Callback() {
            @Override
            public void onStart() {
                // 以最后标记的点（或锁定坐标）作为模拟定位生效位置
                if (sLocationLocked) {
                    mMockLatLng = new LatLng(LOCKED_LATITUDE, LOCKED_LONGITUDE);
                    mMockName = "东城印象C区";
                    mMockCity = "成都市";
                } else if (mMarkLatLngMap != null) {
                    mMockLatLng = mMarkLatLngMap;
                    mMockName = (mMarkName != null && !mMarkName.isEmpty()) ? mMarkName : address;
                    mMockCity = (mMarkCity != null && !mMarkCity.isEmpty()) ? mMarkCity : city;
                }
                mMockActive = true;
                updateLocationDisplay();
            }

            @Override
            public void onStop() {
                mMockActive = false;
                updateLocationDisplay();
            }

            @Override
            public void onLocationChanged(double lng, double lat) {}
        });

        initStoreHistory();

        initSearchView();

        // 申请定位权限（直接启动时申请，不再走欢迎页）
        requestLocationPermission();

        // 注册停止模拟定位广播接收器
        mStopMockRcv = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (mLocationController != null && mLocationController.isRunning()) {
                    mLocationController.onClick(null);
                }
            }
        };
        registerReceiver(mStopMockRcv, new IntentFilter(ACTION_STOP_MOCK_LOCATION));

        // 初始化主界面的当前定位显示
        updateLocationDisplay();
    }

    @Override
    protected void onPause() {
        XLog.i("MainActivity: onPause");
        mMapView.onPause();
        if (mSensorController != null) mSensorController.unregisterListener();
        super.onPause();
    }

    @Override
    protected void onResume() {
        XLog.i("MainActivity: onResume");
        mMapView.onResume();
        if (mSensorController != null) mSensorController.registerListener();
        super.onResume();
    }

    @Override
    protected void onStop() {
        XLog.i("MainActivity: onStop");
        if (mSensorController != null) mSensorController.unregisterListener();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        XLog.i("MainActivity: onDestroy");

        if (mLocationController != null) mLocationController.destroy();
        unregisterReceiver(mStopMockRcv);

        if (mSensorController != null) mSensorController.unregisterListener();

        // 退出时销毁定位
        if (mLocClient != null) mLocClient.stop();
        // 关闭定位图层
        mBaiduMap.setMyLocationEnabled(false);
        mMapView.onDestroy();

        //poi search destroy
        mSuggestionSearch.destroy();

        //close db
        if (mLocationHistoryDB != null) mLocationHistoryDB.close();
        if (mSearchHistoryDB != null) mSearchHistoryDB.close();

        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        moveTaskToBack(false);
    }

    @Override
    public boolean onCreateOptionsMenu(final Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        getMenuInflater().inflate(R.menu.menu_main, menu);
        //找到searchView
        searchItem = menu.findItem(R.id.action_search);
        searchItem.setOnActionExpandListener(new  MenuItem.OnActionExpandListener() {
            @Override
            public boolean onMenuItemActionCollapse(MenuItem item) {
                mSearchLayout.setVisibility(View.INVISIBLE);
                mHistoryLayout.setVisibility(View.INVISIBLE);
                return true;  // Return true to collapse action view
            }
            @Override
            public boolean onMenuItemActionExpand(MenuItem item) {
                mSearchLayout.setVisibility(View.INVISIBLE);
                //展示搜索历史
                showSearchHistory();

                return true;  // Return true to expand action view
            }
        });

        searchView = (SearchView) searchItem.getActionView();
        searchView.setIconified(false);// 设置searchView处于展开状态
        searchView.onActionViewExpanded();// 当展开无输入内容的时候，没有关闭的图标
        searchView.setIconifiedByDefault(true);//默认为true在框内，设置false则在框外
        searchView.setSubmitButtonEnabled(false);//显示提交按钮
        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                try {
                    mSuggestionSearch.requestSuggestion((new SuggestionSearchOption())
                            .keyword(query)
                            .city(mCurrentCity)
                    );
                    //搜索历史 插表参数
                    ContentValues contentValues = new ContentValues();
                    contentValues.put(DataBaseHistorySearch.DB_COLUMN_KEY, query);
                    contentValues.put(DataBaseHistorySearch.DB_COLUMN_DESCRIPTION, "搜索关键字");
                    contentValues.put(DataBaseHistorySearch.DB_COLUMN_IS_LOCATION, DataBaseHistorySearch.DB_SEARCH_TYPE_KEY);
                    contentValues.put(DataBaseHistorySearch.DB_COLUMN_TIMESTAMP, System.currentTimeMillis() / 1000);

                    DataBaseHistorySearch.saveHistorySearch(mSearchHistoryDB, contentValues);
                    mBaiduMap.clear();
                    mSearchLayout.setVisibility(View.INVISIBLE);
                } catch (Exception e) {
                    GoUtils.DisplayToast(MainActivity.this, getResources().getString(R.string.app_error_search));
                    XLog.d(getResources().getString(R.string.app_error_search));
                }

                return true;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                //当输入框内容改变的时候回调
                //搜索历史置为不可见
                mHistoryLayout.setVisibility(View.INVISIBLE);

                if (newText != null && !newText.isEmpty()) {
                    try {
                        mSuggestionSearch.requestSuggestion((new SuggestionSearchOption())
                                .keyword(newText)
                                .city(mCurrentCity)
                        );
                    } catch (Exception e) {
                        GoUtils.DisplayToast(MainActivity.this, getResources().getString(R.string.app_error_search));
                        XLog.d(getResources().getString(R.string.app_error_search));
                    }
                }

                return true;
            }
        });

        // 搜索框的清除按钮(该按钮属于安卓系统图标)
        ImageView closeButton = searchView.findViewById(androidx.appcompat.R.id.search_close_btn);
        closeButton.setOnClickListener(v -> {
            EditText et = findViewById(androidx.appcompat.R.id.search_src_text);
            et.setText("");
            searchView.setQuery("", false);
            mSearchLayout.setVisibility(View.INVISIBLE);
            mHistoryLayout.setVisibility(View.VISIBLE);
        });

        return true;
    }

    /*============================== NavigationView 相关 ==============================*/
    private void initNavigationView() {
        mNavigationView = findViewById(R.id.nav_view);
        mNavigationView.setNavigationItemSelectedListener(item -> {
            int id = item.getItemId();

            if (id == R.id.nav_history) {
                Intent intent = new Intent(MainActivity.this, HistoryActivity.class);

                startActivity(intent);
            } else if (id == R.id.nav_settings) {
                Intent intent = new Intent(MainActivity.this, SettingsActivity.class);
                startActivity(intent);
            } else if (id == R.id.nav_dev) {
                try {
                    Intent intent = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
                    startActivity(intent);
                } catch (Exception e) {
                    GoUtils.DisplayToast(this, getResources().getString(R.string.app_error_dev));
                }
            } else if (id == R.id.nav_feedback) {
                File file = new File(getExternalFilesDir("Logs"), GoApplication.LOG_FILE_NAME);
                GoUtils.shareFile(this, file, item.getTitle().toString());
            } else if (id == R.id.nav_contact) {
                sLocationLocked = !sLocationLocked;
                DrawerLayout drawer = findViewById(R.id.drawer_layout);
                Snackbar.make(drawer, sLocationLocked ? "已锁定定位" : "已解锁定位", Snackbar.LENGTH_SHORT).show();
                updateLocationDisplay();

            }else if (id == R.id.nav_photo) {
                openGalleryForMultipleSelection();
            }
            else if (id == R.id.nav_autoclick) {
                startAutoClickSequence();
            }
            DrawerLayout drawer = findViewById(R.id.drawer_layout);
            drawer.closeDrawer(GravityCompat.START);

            return true;
        });
        initUserInfo();
    }


    // 在Activity/Fragment中添加以下方法
    private void openGalleryForMultipleSelection() {
        // 检查存储权限（Android 6.0+需要动态请求）
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.READ_EXTERNAL_STORAGE},
                    PERMISSION_REQUEST_STORAGE);
            return;
        }

        // 统一使用系统选择器（所有 Android 版本/品牌都可靠支持多选），
        // 避免指定品牌相册包名时因 Activity 不匹配导致拉起失败卡住
        Intent fallbackIntent = new Intent(Intent.ACTION_GET_CONTENT);
        fallbackIntent.setType("image/*");
        fallbackIntent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        Intent chooser = Intent.createChooser(fallbackIntent, "选择图片");
        imagePickerLauncher.launch(chooser);
    }

    /**
     * 开启连点序列
     */
    private void startAutoClickSequence() {
        // 检查悬浮窗权限（Android 6.0+ 需动态申请）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            GoUtils.showEnableFloatWindowDialog(this);
            XLog.e("无悬浮窗权限，无法启动连点服务!");
            return;
        }

        // 检查无障碍服务是否已开启
        if (!GoUtils.isAccessibilityServiceEnabled(this, com.shangban.gogogo.autoclick.AutoClickService.class)) {
            GoUtils.showEnableAccessibilityServiceDialog(this);
            return;
        }

        // 如果服务已经在运行，直接重新显示悬浮窗
        com.shangban.gogogo.autoclick.AutoClickService existingService =
                com.shangban.gogogo.autoclick.AutoClickService.getInstance();
        if (existingService != null) {
            existingService.showFloatingControl();
            return;
        }

        // 启动服务
        Intent intent = new Intent(this, com.shangban.gogogo.autoclick.AutoClickService.class);
        startService(intent);
    }




    private void handleSelectedImage(Uri uri) {
        // 处理前先给用户反馈，避免"点了没反应"
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) {
                GoUtils.DisplayToast(MainActivity.this, "正在处理图片...");
            }
        });

        new Thread(() -> {
            try {
                // ===== 1. 通过 InputStream 读取原图（不依赖 DATA 列查询，避免 OPPO 等 ROM 阻塞）=====
                ContentResolver resolver = getContentResolver();
                Bitmap watermarkedBitmap;
                try (InputStream in = resolver.openInputStream(uri)) {
                    if (in == null) throw new IOException("无法打开图片");
                    watermarkedBitmap = mWatermarkHelper.addCustomWatermark(in, generateWatermarkText());
                }

                // ===== 2. 通过MediaStore直接保存到公共相册 =====
                ContentValues values = new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME, generateUniqueFileName());
                values.put(MediaStore.Images.Media.MIME_TYPE, IMAGE_MIME_TYPE);
                values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES); // 保存到相册目录
                values.put(MediaStore.Images.Media.IS_PENDING, 1); // 标记为正在写入

                // 插入媒体库记录（Android 10+无需权限）
                Uri savedUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                if (savedUri == null) throw new IOException("无法创建媒体条目");

                // ===== 3. 写入水印位图 =====
                try (OutputStream out = resolver.openOutputStream(savedUri)) {
                    watermarkedBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out);
                }
                if (watermarkedBitmap != null && !watermarkedBitmap.isRecycled()) {
                    watermarkedBitmap.recycle();
                }

                // ===== 4. 标记写入完成 =====
                values.clear();
                values.put(MediaStore.Images.Media.IS_PENDING, 0);
                resolver.update(savedUri, values, null, null);

                // ===== 5. 获取最终保存路径 =====
                String finalPath = getPublicPathFromUri(savedUri);

                // ===== 6. 显示成功提示 =====
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    String successMsg = "图片已保存至相册:\n" + finalPath;
                    GoUtils.DisplayToast(MainActivity.this, successMsg);
                    Log.d("SavePath", successMsg);
                });

            } catch (IOException e) {
                Log.e("ImageHandler", "保存失败", e);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    GoUtils.DisplayToast(MainActivity.this, "保存失败: " + e.getMessage());
                });
            }
        }).start();
    }

    /**
     * 生成唯一文件名（时间戳+随机数）
     */
    private String generateUniqueFileName() {
        return "IMG_" + System.currentTimeMillis() + "_" + new Random().nextInt(1000) + ".jpg";
    }

    /**
     * 从Uri获取真实路径（仅Android 15需要）
     */
    private String getPublicPathFromUri(Uri uri) {
        // 用超时保护，避免查询 DATA 列在某些 ROM 上长时间阻塞
        final String[] result = {null};
        Thread t = new Thread(() -> {
            try {
                result[0] = queryImageDataColumn(uri);
            } catch (Exception ignored) {}
        });
        t.start();
        try {
            t.join(2000); // 最多等 2 秒
        } catch (InterruptedException ignored) {}
        return result[0] != null ? result[0] : uri.getPath();
    }

    /** 从 Uri 查询 MediaStore DATA 列（图片真实路径），失败或不存在时返回 null */
    private String queryImageDataColumn(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri,
                new String[]{MediaStore.Images.Media.DATA}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                return cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATA));
            }
        } catch (Exception e) {
            Log.e("PathHelper", "获取路径失败", e);
        }
        return null;
    }

    /**
     * 生成水印文本
     * 若模拟定位已启动，以模拟定位生效坐标（mMockLatLng）逆编码为准；
     * 否则以最后设置的定位位置（mMarkName + mMarkCity）为准
     */
    private String generateWatermarkText() {
        // 模拟定位已启动：以启动时定格的模拟定位位置为准
        if (mMockActive) {
            String name = (mMockName != null && !mMockName.isEmpty()) ? mMockName : "东城印象C区";
            String cityText = (mMockCity != null && !mMockCity.isEmpty()) ? mMockCity : "成都市";
            return name + " · " + cityText;
        }
        // 未启动模拟定位：跟随最后操作（搜索/点地图）
        if (sLocationLocked) {
            return "东城印象C区 · 成都市";
        }
        String name = (mMarkName != null && !mMarkName.isEmpty()) ? mMarkName : address;
        String cityText = (mMarkCity != null && !mMarkCity.isEmpty()) ? mMarkCity : city;
        return name + " · " + cityText;
    }

    /** 更新主界面上的当前定位地址显示 */
    private void updateLocationDisplay() {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            TextView tvLoc = findViewById(R.id.tv_current_location);
            if (tvLoc != null) {
                String prefix = mMockActive ? "模拟定位：" : "当前定位：";
                tvLoc.setText(prefix + generateWatermarkText());
            }
        });
    }















    private static final int PERMISSION_REQUEST_LOCATION = 101;

    // 申请定位权限（首次启动时申请）
    private void requestLocationPermission() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            }, PERMISSION_REQUEST_LOCATION);
        }
    }

    // 处理权限请求结果
    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_STORAGE && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            openGalleryForMultipleSelection();
        }
    }
    private void initUserInfo() {
        View navHeaderView = mNavigationView.getHeaderView(0);

        TextView mUserName = navHeaderView.findViewById(R.id.user_name);
        ImageView mUserIcon = navHeaderView.findViewById(R.id.user_icon);

        if (sharedPreferences.getString("setting_reg_code", null) != null) {
            mUserName.setText(getResources().getString(R.string.app_author));
        } else {
            mUserIcon.setOnClickListener(v -> {
                DrawerLayout drawer = findViewById(R.id.drawer_layout);

                if (drawer.isDrawerOpen(GravityCompat.START)) {
                    drawer.closeDrawer(GravityCompat.START);
                }
                Uri uri = Uri.parse("https://gitee.com/itexp/gogogo");
                Intent intent = new Intent(Intent.ACTION_VIEW, uri);
                startActivity(intent);
            });

            mUserName.setOnClickListener(v -> {
                DrawerLayout drawer = findViewById(R.id.drawer_layout);

                if (drawer.isDrawerOpen(GravityCompat.START)) {
                    drawer.closeDrawer(GravityCompat.START);
                }
                showRegisterDialog();
            });
        }
    }

    public void showRegisterDialog() {
        final android.app.AlertDialog alertDialog = new android.app.AlertDialog.Builder(this).create();
        alertDialog.show();
        alertDialog.setCancelable(false);
        Window window = alertDialog.getWindow();
        if (window != null) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            window.setContentView(R.layout.register);
            window.setGravity(Gravity.CENTER);
            window.setWindowAnimations(R.style.DialogAnimFadeInFadeOut);

            final TextView mRegReq = window.findViewById(R.id.reg_request);
            final TextView regResp = window.findViewById(R.id.reg_response);

            final TextView regUserName = window.findViewById(R.id.reg_user_name);
            regUserName.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {

                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (s.length() >= 3) {
                        try {
                            mReg.put("UserName", s.toString());
                            mRegReq.setText(mReg.toString());
                        } catch (JSONException e) {
                            XLog.e("ERROR: username");
                        }
                    }
                }

                @Override
                public void afterTextChanged(Editable s) {

                }
            });

            DatePicker mDatePicker = window.findViewById(R.id.date_picker);
            mDatePicker.setOnDateChangedListener((view, year, monthOfYear, dayOfMonth) -> {
                try {
                    mReg.put("DateTime", 1111);
                    mRegReq.setText(mReg.toString());
                } catch (JSONException e) {
                    XLog.e("ERROR: DateTime");
                }
            });

            mPtlCheckBox = window.findViewById(R.id.reg_check);
            mPtlCheckBox.setOnClickListener(v -> {
                if (mPtlCheckBox.isChecked()) {
                    showProtocolDialog();
                }
            });

            TextView regCancel = window.findViewById(R.id.reg_cancel);
            regCancel.setOnClickListener(v -> alertDialog.cancel());

            TextView regAgree = window.findViewById(R.id.reg_agree);
            regAgree.setOnClickListener(v -> {
                if (!mPtlCheckBox.isChecked()) {
                    GoUtils.DisplayToast(this, getResources().getString(R.string.app_error_protocol));
                    return;
                }
                if (TextUtils.isEmpty(regUserName.getText())) {
                    GoUtils.DisplayToast(this,  getResources().getString(R.string.app_error_username));
                    return;
                }
                if (TextUtils.isEmpty(regResp.getText())) {
                    GoUtils.DisplayToast(this, getResources().getString(R.string.app_error_code));
                    return;
                }
                try {
                    mReg.put("RegReq", mReg.toString());
                    mReg.put("ReqResp", regResp.toString());

                } catch (JSONException e) {
                    XLog.e("ERROR: reg req");
                }

                alertDialog.cancel();
            });
        }
    }

    private void showProtocolDialog() {
        final android.app.AlertDialog alertDialog = new android.app.AlertDialog.Builder(this).create();
        alertDialog.show();
        alertDialog.setCancelable(false);
        Window window = alertDialog.getWindow();
        if (window != null) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);      // 防止出现闪屏
            window.setContentView(R.layout.user_agreement);
            window.setGravity(Gravity.CENTER);
            window.setWindowAnimations(R.style.DialogAnimFadeInFadeOut);

            TextView tvContent = window.findViewById(R.id.tv_content);
            Button tvCancel = window.findViewById(R.id.tv_cancel);
            Button tvAgree = window.findViewById(R.id.tv_agree);
            SpannableStringBuilder ssb = new SpannableStringBuilder();
            ssb.append(getResources().getString(R.string.app_agreement));

            tvContent.setMovementMethod(LinkMovementMethod.getInstance());
            tvContent.setText(ssb, TextView.BufferType.SPANNABLE);

            tvCancel.setOnClickListener(v -> {
                mPtlCheckBox.setChecked(false);
                alertDialog.cancel();
            });

            tvAgree.setOnClickListener(v -> {
                mPtlCheckBox.setChecked(true);
                alertDialog.cancel();
            });
        }
    }

    /*============================== 主界面地图 相关 ==============================*/
    private void initMap() {
        // 地图初始化
        mMapView = findViewById(R.id.bdMapView);
        mMapView.showZoomControls(false);
        mBaiduMap = mMapView.getMap();
        mBaiduMap.setMapType(BaiduMap.MAP_TYPE_NORMAL);
        mBaiduMap.setMyLocationEnabled(true);

        mBaiduMap.setOnMapClickListener(new BaiduMap.OnMapClickListener() {
            /**
             * 单击地图
             */
            @Override
            public void onMapClick(LatLng point) {
                mMarkLatLngMap = point;
                markMap();
                mGeoCoder.reverseGeoCode(new ReverseGeoCodeOption().location(point));
            }
            /**
             * 单击地图中的POI点
             */
            @Override
            public void onMapPoiClick(MapPoi poi) {
                mMarkLatLngMap = poi.getPosition();
                markMap();
            }
        });
        mBaiduMap.setOnMapLongClickListener(new BaiduMap.OnMapLongClickListener() {
            /**
             * 长按地图
             */
            @Override
            public void onMapLongClick(LatLng point) {
                mMarkLatLngMap = point;
                markMap();
                mGeoCoder.reverseGeoCode(new ReverseGeoCodeOption().location(point));
            }
        });
        mBaiduMap.setOnMapDoubleClickListener(new BaiduMap.OnMapDoubleClickListener() {
            /**
             * 双击地图
             */
            @Override
            public void onMapDoubleClick(LatLng point) {
                mBaiduMap.animateMapStatus(MapStatusUpdateFactory.zoomIn());
            }
        });

        View poiView = View.inflate(MainActivity.this, R.layout.location_poi_info, null);
        TextView poiAddress = poiView.findViewById(R.id.poi_address);
        TextView poiLongitude = poiView.findViewById(R.id.poi_longitude);
        TextView poiLatitude = poiView.findViewById(R.id.poi_latitude);
        ImageButton ibSave = poiView.findViewById(R.id.poi_save);
        ibSave.setOnClickListener(v -> {
            recordCurrentLocation(mMarkLatLngMap.longitude, mMarkLatLngMap.latitude);
            GoUtils.DisplayToast(this, getResources().getString(R.string.app_location_save));
        });
        ImageButton ibCopy = poiView.findViewById(R.id.poi_copy);
        ibCopy.setOnClickListener(v -> {
            //获取剪贴板管理器：
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            // 创建普通字符型ClipData
            ClipData mClipData = ClipData.newPlainText("Label", mMarkLatLngMap.toString());
            // 将 ClipData内容放到系统剪贴板里。
            cm.setPrimaryClip(mClipData);

            GoUtils.DisplayToast(this,  getResources().getString(R.string.app_location_copy));
        });
        ImageButton ibShare = poiView.findViewById(R.id.poi_share);
        ibShare.setOnClickListener(v -> GoUtils.shareText(MainActivity.this, "分享位置", poiLongitude.getText()+","+poiLatitude.getText()));
        ImageButton ibFly = poiView.findViewById(R.id.poi_fly);
        ibFly.setOnClickListener(v -> { if (mLocationController != null) mLocationController.onClick(v); });
        mGeoCoder = GeoCoder.newInstance();
        mGeoCoder.setOnGetGeoCodeResultListener(new OnGetGeoCoderResultListener() {
            @Override
            public void onGetGeoCodeResult(GeoCodeResult geoCodeResult) {
                XLog.i(geoCodeResult.getLocation());
            }

            @Override
            public void onGetReverseGeoCodeResult(ReverseGeoCodeResult reverseGeoCodeResult) {
                if (reverseGeoCodeResult == null || reverseGeoCodeResult.error != SearchResult.ERRORNO.NO_ERROR) {
                    XLog.i("逆地理位置失败!");
                } else {
                    mMarkName = String.valueOf(reverseGeoCodeResult.getAddress());
                    poiLatitude.setText(String.valueOf(reverseGeoCodeResult.getLocation().latitude));
                    poiLongitude.setText(String.valueOf(reverseGeoCodeResult.getLocation().longitude));

                    // 添加输出语句
                    // 获取 PoiInfo 列表并检查是否为空
                    List<PoiInfo> poiList = reverseGeoCodeResult.getPoiList();
                    if (poiList != null && !poiList.isEmpty()) {
                        // 获取第一个 PoiInfo 的名称
                        PoiInfo firstPoi = poiList.get(0);

                        String firstPoiName = firstPoi.getName();
                        city = String.valueOf(firstPoi.getCity());
                        mMarkCity = city;
                        address=firstPoiName;
                        mMarkName = firstPoiName;
                        String firstAddress = firstPoi.getAddress();
                        etSearch.setText(firstPoiName);
                        etSearch.setSelection(etSearch.getText().length());
                        XLog.i("第一个 PoiInfo 的名称是: " + firstPoiName);
                        poiAddress.setText(firstAddress + "\n" + firstPoiName);


                        final InfoWindow mInfoWindow = new InfoWindow(poiView, reverseGeoCodeResult.getLocation(), -100);
                        mBaiduMap.showInfoWindow(mInfoWindow);
                    }

                    // 逆编码成功后更新主界面的当前定位显示
                    updateLocationDisplay();

                }
            }
        });

        mSensorController = new SensorController();
        mSensorController.init(this);
    }

    //开启地图的定位图层
    private void initMapLocation() {
        try {
            // 定位初始化
            mLocClient = new LocationClient(this);
            mLocClient.registerLocationListener(new BDAbstractLocationListener() {
                @Override
                public void onReceiveLocation(BDLocation bdLocation) {
                    if (bdLocation == null || mMapView == null) {
                        return;
                    }

                    mCurrentCity = bdLocation.getCity();
                    double latitude = bdLocation.getLatitude();
                    double longitude = bdLocation.getLongitude();
                    int locType = bdLocation.getLocType();

                    // 只有定位成功且坐标有效时才处理
                    if ((locType == BDLocation.TypeGpsLocation || locType == BDLocation.TypeNetWorkLocation)
                            && latitude != 0.0 && longitude != 0.0) {

                        mCurrentLat = latitude;
                        mCurrentLon = longitude;

                        MyLocationData locData = new MyLocationData.Builder()
                                .accuracy(bdLocation.getRadius())
                                .direction(mSensorController.mCurrentDirection)
                                .latitude(latitude)
                                .longitude(longitude).build();
                        mBaiduMap.setMyLocationData(locData);

                        // 首次定位成功时才移动地图
                        if (isFirstLoc) {
                            isFirstLoc = false;
                            mMarkLatLngMap = new LatLng(latitude, longitude);
                            MapStatus.Builder builder = new MapStatus.Builder();
                            builder.target(mMarkLatLngMap).zoom(MAP_ZOOM_LEVEL);
                            mBaiduMap.animateMapStatus(MapStatusUpdateFactory.newMapStatus(builder.build()));
                        }
                    } else {
                        // 定位失败时不输出日志
                    }
                }
                /**
                 * 错误的状态码
                 * <a><a href="http://lbsyun.baidu.com/index.php?title=android-locsdk/guide/addition-func/error-code">...</a></a>
                 * <p>
                 * 回调定位诊断信息，开发者可以根据相关信息解决定位遇到的一些问题
                 *
                 * @param locType      当前定位类型
                 * @param diagnosticType  诊断类型（1~9）
                 * @param diagnosticMessage 具体的诊断信息释义
                 */
                @Override
                public void onLocDiagnosticMessage(int locType, int diagnosticType, String diagnosticMessage) {
                    // 定位诊断信息不再输出日志
                }
            });
            LocationClientOption locationOption = getLocationClientOption();
            //需将配置好的LocationClientOption对象，通过setLocOption方法传递给LocationClient对象使用
            mLocClient.setLocOption(locationOption);
            //开始定位
            mLocClient.start();
        } catch (Exception e) {
            XLog.e("ERROR: initMapLocation");
        }
    }

    @NonNull
    private static LocationClientOption getLocationClientOption() {
        LocationClientOption locationOption = new LocationClientOption();
        //可选，默认高精度，设置定位模式，高精度，低功耗，仅设备
        locationOption.setLocationMode(LocationClientOption.LocationMode.Hight_Accuracy);
        //可选，默认gcj02，设置返回的定位结果坐标系，如果配合百度地图使用，建议设置为bd09ll;
        locationOption.setCoorType("bd09ll");
        //可选，默认0，即仅定位一次，设置发起连续定位请求的间隔需要大于等于1000ms才是有效的
        locationOption.setScanSpan(LOCATION_SCAN_INTERVAL_MS);
        //可选，设置是否需要地址信息，默认不需要
        locationOption.setIsNeedAddress(true);
        //可选，设置是否需要设备方向结果
        locationOption.setNeedDeviceDirect(false);
        //可选，默认false，设置是否当gps有效时按照1S1次频率输出GPS结果
        locationOption.setLocationNotify(true);
        //可选，默认true，定位SDK内部是一个SERVICE，并放到了独立进程，设置是否在stop的时候杀死这个进程，默认不杀死
        locationOption.setIgnoreKillProcess(true);
        //可选，默认false，设置是否需要位置语义化结果，可以在BDLocation.getLocationDescribe里得到，结果类似于"在北京天安门附近"
        locationOption.setIsNeedLocationDescribe(false);
        //可选，默认false，设置是否需要POI结果，可以在BDLocation.getPoiList里得到
        locationOption.setIsNeedLocationPoiList(false);
        //可选，默认false，设置是否收集CRASH信息，默认收集
        locationOption.SetIgnoreCacheException(true);
        //可选，默认false，设置是否开启Gps定位
        //locationOption.setOpenGps(true);
        locationOption.setOpenGnss(true);
        //可选，默认false，设置定位时是否需要海拔信息，默认不需要，除基础定位版本都可用
        locationOption.setIsNeedAltitude(false);
        return locationOption;
    }

    //地图上各按键的监听
    private void initMapButton() {
        RadioGroup mGroupMapType = this.findViewById(R.id.RadioGroupMapType);
        mGroupMapType.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.mapNormal) {
                mBaiduMap.setMapType(BaiduMap.MAP_TYPE_NORMAL);
            }

            if (checkedId == R.id.mapSatellite) {
                mBaiduMap.setMapType(BaiduMap.MAP_TYPE_SATELLITE);
            }
        });

        ImageButton curPosBtn = this.findViewById(R.id.cur_position);
        curPosBtn.setOnClickListener(v -> resetMap());

        ImageButton zoomInBtn = this.findViewById(R.id.zoom_in);
        zoomInBtn.setOnClickListener(v -> mBaiduMap.animateMapStatus(MapStatusUpdateFactory.zoomIn()));

        ImageButton zoomOutBtn = this.findViewById(R.id.zoom_out);
        zoomOutBtn.setOnClickListener(v -> mBaiduMap.animateMapStatus(MapStatusUpdateFactory.zoomOut()));

        ImageButton inputPosBtn = this.findViewById(R.id.input_pos);
        inputPosBtn.setOnClickListener(v -> {
            AlertDialog dialog;
            AlertDialog.Builder builder = new AlertDialog.Builder(MainActivity.this);
            builder.setTitle("请输入经度和纬度");
            View view = LayoutInflater.from(MainActivity.this).inflate(R.layout.location_input, null);
            builder.setView(view);
            dialog = builder.show();

            EditText dialog_lng = view.findViewById(R.id.joystick_longitude);
            EditText dialog_lat = view.findViewById(R.id.joystick_latitude);
            RadioButton rbBD = view.findViewById(R.id.pos_type_bd);

            Button btnGo = view.findViewById(R.id.input_position_ok);
            btnGo.setOnClickListener(v2 -> {
                String dialog_lng_str = dialog_lng.getText().toString();
                String dialog_lat_str = dialog_lat.getText().toString();

                if (TextUtils.isEmpty(dialog_lng_str) || TextUtils.isEmpty(dialog_lat_str)) {
                    GoUtils.DisplayToast(MainActivity.this,getResources().getString(R.string.app_error_input));
                } else {
                    double dialog_lng_double = Double.parseDouble(dialog_lng_str);
                    double dialog_lat_double = Double.parseDouble(dialog_lat_str);

                    if (dialog_lng_double > 180.0 || dialog_lng_double < -180.0) {
                        GoUtils.DisplayToast(MainActivity.this,  getResources().getString(R.string.app_error_longitude));
                    } else {
                        if (dialog_lat_double > 90.0 || dialog_lat_double < -90.0) {
                            GoUtils.DisplayToast(MainActivity.this,  getResources().getString(R.string.app_error_latitude));
                        } else {
                            if (rbBD.isChecked()) {
                                mMarkLatLngMap = new LatLng(dialog_lat_double, dialog_lng_double);
                            } else {
                                double[] bdLonLat = MapUtils.wgs2bd09(dialog_lat_double, dialog_lng_double);
                                mMarkLatLngMap = new LatLng(bdLonLat[1], bdLonLat[0]);
                            }
                            mMarkName = "手动输入的坐标";

                            markMap();

                            MapStatusUpdate mapstatusupdate = MapStatusUpdateFactory.newLatLng(mMarkLatLngMap);
                            mBaiduMap.setMapStatus(mapstatusupdate);
                            updateLocationDisplay();

                            dialog.dismiss();
                        }
                    }
                }
            });

            Button btnCancel = view.findViewById(R.id.input_position_cancel);
            btnCancel.setOnClickListener(v1 -> dialog.dismiss());
        });
    }

    // 在地图上绘制标记（清除旧标记后叠加），供 markMap 与 showLocation 复用
    private static void drawMarker(LatLng point) {
        MarkerOptions ooA = new MarkerOptions().position(point).icon(mMapIndicator);
        mBaiduMap.clear();
        mBaiduMap.addOverlay(ooA);
    }

    //标定选择的位置
    private void markMap() {
        if (mMarkLatLngMap != null) {
            drawMarker(mMarkLatLngMap);
        }
    }

    // 将指定经纬度移动到地图中心并标记（消除多处 POI 点击流程的重复）
    private double[] focusOnLocation(String lng, String lat, String name) {
        double dLng = Double.parseDouble(lng);
        double dLat = Double.parseDouble(lat);
        mMarkName = name;
        mMarkLatLngMap = new LatLng(dLat, dLng);
        mBaiduMap.setMapStatus(MapStatusUpdateFactory.newLatLng(mMarkLatLngMap));
        etSearch.setText(name);
        etSearch.setSelection(etSearch.getText().length());
        markMap();
        updateLocationDisplay();
        return MapUtils.bd2wgs(dLng, dLat);
    }

    private void resetMap() {
        mBaiduMap.clear();
        mMarkLatLngMap = null;

        MyLocationData locData = new MyLocationData.Builder()
                .latitude(mCurrentLat)
                .longitude(mCurrentLon)
                .direction(mSensorController.mCurrentDirection)
                .build();
        mBaiduMap.setMyLocationData(locData);

        MapStatus.Builder builder = new MapStatus.Builder();
        builder.target(new LatLng(mCurrentLat, mCurrentLon)).zoom(MAP_ZOOM_LEVEL);
        mBaiduMap.animateMapStatus(MapStatusUpdateFactory.newMapStatus(builder.build()));
    }

    // 在地图上显示位置
    public static boolean showLocation(String name, String bd09Longitude, String bd09Latitude) {
        boolean ret = true;

        try {
            if (!bd09Longitude.isEmpty() && !bd09Latitude.isEmpty()) {
                mMarkName = name;
                mMarkLatLngMap = new LatLng(Double.parseDouble(bd09Latitude), Double.parseDouble(bd09Longitude));
                drawMarker(mMarkLatLngMap);
                MapStatusUpdate mapstatusupdate = MapStatusUpdateFactory.newLatLng(mMarkLatLngMap);
                mBaiduMap.setMapStatus(mapstatusupdate);
            }
        } catch (Exception e) {
            ret = false;
            XLog.e("ERROR: showHistoryLocation");
        }

        return ret;
    }

    /*============================== 历史记录 相关 ==============================*/
    private void initStoreHistory() {
        try {
            // 定位历史
            DataBaseHistoryLocation dbLocation = new DataBaseHistoryLocation(getApplicationContext());
            mLocationHistoryDB = dbLocation.getWritableDatabase();
            // 搜索历史
            DataBaseHistorySearch dbHistory = new DataBaseHistorySearch(getApplicationContext());
            mSearchHistoryDB = dbHistory.getWritableDatabase();
        } catch (Exception e) {
            XLog.e("ERROR: sqlite init error");
        }
    }

    //获取查询历史
    private List<Map<String, Object>> getSearchHistory() {
        List<Map<String, Object>> data = new ArrayList<>();

        try (Cursor cursor = mSearchHistoryDB.query(DataBaseHistorySearch.TABLE_NAME, null,
                DataBaseHistorySearch.DB_COLUMN_ID + " > ?", new String[] {"0"},
                null, null, DataBaseHistorySearch.DB_COLUMN_TIMESTAMP + " DESC", null)) {

            while (cursor.moveToNext()) {
                Map<String, Object> searchHistoryItem = new HashMap<>();
                searchHistoryItem.put(DataBaseHistorySearch.DB_COLUMN_KEY, cursor.getString(1));
                searchHistoryItem.put(DataBaseHistorySearch.DB_COLUMN_DESCRIPTION, cursor.getString(2));
                searchHistoryItem.put(DataBaseHistorySearch.DB_COLUMN_TIMESTAMP, "" + cursor.getInt(3));
                searchHistoryItem.put(DataBaseHistorySearch.DB_COLUMN_IS_LOCATION, "" + cursor.getInt(4));
                searchHistoryItem.put(DataBaseHistorySearch.DB_COLUMN_LONGITUDE_CUSTOM, cursor.getString(7));
                searchHistoryItem.put(DataBaseHistorySearch.DB_COLUMN_LATITUDE_CUSTOM, cursor.getString(8));
                data.add(searchHistoryItem);
            }
        } catch (Exception e) {
            XLog.e("ERROR: getSearchHistory");
        }

        return data;
    }

    // 查询并展示搜索历史（消除多处重复的查询 + SimpleAdapter 构造 + 显示逻辑）
    private void showSearchHistory() {
        List<Map<String, Object>> data = getSearchHistory();
        if (!data.isEmpty()) {
            mSearchHistoryList.setAdapter(buildSearchHistoryAdapter(data));
            mHistoryLayout.setVisibility(View.VISIBLE);
        }
    }

    // 构造搜索历史列表适配器
    private SimpleAdapter buildSearchHistoryAdapter(List<Map<String, Object>> data) {
        return new SimpleAdapter(
                MainActivity.this,
                data,
                R.layout.search_item,
                new String[] {DataBaseHistorySearch.DB_COLUMN_KEY,
                        DataBaseHistorySearch.DB_COLUMN_DESCRIPTION,
                        DataBaseHistorySearch.DB_COLUMN_TIMESTAMP,
                        DataBaseHistorySearch.DB_COLUMN_IS_LOCATION,
                        DataBaseHistorySearch.DB_COLUMN_LONGITUDE_CUSTOM,
                        DataBaseHistorySearch.DB_COLUMN_LATITUDE_CUSTOM},
                new int[] {R.id.search_key,
                        R.id.search_description,
                        R.id.search_timestamp,
                        R.id.search_isLoc,
                        R.id.search_longitude,
                        R.id.search_latitude});
    }

    // 构造位置历史插表参数（消除多处重复的 ContentValues 填充）
    private ContentValues buildLocationValues(String locationName, double[] latLng, double lng, double lat) {
        ContentValues values = new ContentValues();
        values.put(DataBaseHistoryLocation.DB_COLUMN_LOCATION, locationName);
        values.put(DataBaseHistoryLocation.DB_COLUMN_LONGITUDE_WGS84, String.valueOf(latLng[0]));
        values.put(DataBaseHistoryLocation.DB_COLUMN_LATITUDE_WGS84, String.valueOf(latLng[1]));
        values.put(DataBaseHistoryLocation.DB_COLUMN_TIMESTAMP, System.currentTimeMillis() / 1000);
        values.put(DataBaseHistoryLocation.DB_COLUMN_LONGITUDE_CUSTOM, Double.toString(lng));
        values.put(DataBaseHistoryLocation.DB_COLUMN_LATITUDE_CUSTOM, Double.toString(lat));
        return values;
    }

    // 构造搜索结果历史插表参数（消除多处重复的 ContentValues 填充）
    private ContentValues buildSearchResultValues(String key, String description, String lng, String lat, double[] latLng) {
        ContentValues contentValues = new ContentValues();
        contentValues.put(DataBaseHistorySearch.DB_COLUMN_KEY, key);
        contentValues.put(DataBaseHistorySearch.DB_COLUMN_DESCRIPTION, description);
        contentValues.put(DataBaseHistorySearch.DB_COLUMN_IS_LOCATION, DataBaseHistorySearch.DB_SEARCH_TYPE_RESULT);
        contentValues.put(DataBaseHistorySearch.DB_COLUMN_LONGITUDE_CUSTOM, lng);
        contentValues.put(DataBaseHistorySearch.DB_COLUMN_LATITUDE_CUSTOM, lat);
        contentValues.put(DataBaseHistorySearch.DB_COLUMN_LONGITUDE_WGS84, String.valueOf(latLng[0]));
        contentValues.put(DataBaseHistorySearch.DB_COLUMN_LATITUDE_WGS84, String.valueOf(latLng[1]));
        contentValues.put(DataBaseHistorySearch.DB_COLUMN_TIMESTAMP, System.currentTimeMillis() / 1000);
        return contentValues;
    }

    // 记录请求的位置信息
    void recordCurrentLocation(double lng, double lat) {
        //参数坐标系：bd09
        final String safeCode = getResources().getString(R.string.safecode);
        final String ak = getResources().getString(R.string.ak);
        double[] latLng = MapUtils.bd2wgs(lng, lat);
        //bd09坐标的位置信息
        String mapApiUrl = "https://api.map.baidu.com/reverse_geocoding/v3/?ak=" + ak + "&output=json&coordtype=bd09ll" + "&location=" + lat + "," + lng + "&mcode=" + safeCode;

        okhttp3.Request request = new okhttp3.Request.Builder().url(mapApiUrl).get().build();
        final Call call = mOkHttpClient.newCall(request);
        call.enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                //http 请求失败
                XLog.e("HTTP: HTTP GET FAILED");
                DataBaseHistoryLocation.saveHistoryLocation(mLocationHistoryDB, buildLocationValues(mMarkName, latLng, lng, lat));
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) throws IOException {
                ResponseBody responseBody = response.body();
                if (responseBody != null) {
                String resp = responseBody.string();
                String locationName = mMarkName;
                try {
                    JSONObject getRetJson = new JSONObject(resp);

                    //位置获取成功
                    if (Integer.parseInt(getRetJson.getString("status")) == 0) {
                        JSONObject posInfoJson = getRetJson.getJSONObject("result");
                        locationName = posInfoJson.getString("formatted_address");
                    }
                } catch (JSONException e) {
                    XLog.e("JSON: resolve json error");
                }
                DataBaseHistoryLocation.saveHistoryLocation(mLocationHistoryDB, buildLocationValues(locationName, latLng, lng, lat));
                }
            }
        });
    }

    /*============================== SearchView 相关 ==============================*/
    private void initSearchView() {
        mSearchLayout = findViewById(R.id.search_linear);
        mHistoryLayout = findViewById(R.id.search_history_linear);

        mSearchList = findViewById(R.id.search_list_view);
        mSearchList.setOnItemClickListener((parent, view, position, id) -> {
            String lng = ((TextView) view.findViewById(R.id.poi_longitude)).getText().toString();
            String lat = ((TextView) view.findViewById(R.id.poi_latitude)).getText().toString();
            String name = ((TextView) view.findViewById(R.id.poi_name)).getText().toString();
            double[] latLng = focusOnLocation(lng, lat, name);

            // 记录定位位置的城市（description 形如 "成都市 成华区"，取第一段）
            String description = ((TextView) view.findViewById(R.id.poi_address)).getText().toString();
            String firstCity = description != null ? description.trim().split("\\s+")[0] : null;
            if (firstCity != null && !firstCity.isEmpty()) {
                mMarkCity = firstCity;
            }

            //搜索历史 插表参数
            DataBaseHistorySearch.saveHistorySearch(mSearchHistoryDB,
                    buildSearchResultValues(name, description, lng, lat, latLng));
            mSearchLayout.setVisibility(View.INVISIBLE);
            searchItem.collapseActionView();
        });
        //搜索历史列表的点击监听
        mSearchHistoryList = findViewById(R.id.search_history_list_view);
        mSearchHistoryList.setOnItemClickListener((parent, view, position, id) -> {
            String searchDescription = ((TextView) view.findViewById(R.id.search_description)).getText().toString();
            String searchKey = ((TextView) view.findViewById(R.id.search_key)).getText().toString();
            String searchIsLoc = ((TextView) view.findViewById(R.id.search_isLoc)).getText().toString();

            //如果是定位搜索
            if (searchIsLoc.equals("1")) {
                String lng = ((TextView) view.findViewById(R.id.search_longitude)).getText().toString();
                String lat = ((TextView) view.findViewById(R.id.search_latitude)).getText().toString();
                double[] latLng = focusOnLocation(lng, lat, searchKey);

                // 记录定位位置的城市（searchDescription 形如 "成都市 成华区"）
                String[] cityParts = searchDescription != null ? searchDescription.trim().split("\\s+") : new String[0];
                if (cityParts.length > 0 && !cityParts[0].isEmpty()) {
                    mMarkCity = cityParts[0];
                }

                //设置列表不可见
                mHistoryLayout.setVisibility(View.INVISIBLE);
                searchItem.collapseActionView();
                //更新表
                DataBaseHistorySearch.saveHistorySearch(mSearchHistoryDB,
                        buildSearchResultValues(searchKey, searchDescription, lng, lat, latLng));
            } else if (searchIsLoc.equals("0")) { //如果仅仅是搜索
                try {
                    searchView.setQuery(searchKey, true);
                } catch (Exception e) {
                    GoUtils.DisplayToast(this, getResources().getString(R.string.app_error_search));
                    XLog.e(getResources().getString(R.string.app_error_search));
                }
            } else {
                XLog.e(getResources().getString(R.string.app_error_param));
            }
        });
        mSearchHistoryList.setOnItemLongClickListener((parent, view, position, id) -> {
            new AlertDialog.Builder(MainActivity.this)
                    .setTitle("警告")//这里是表头的内容
                    .setMessage("确定要删除该项搜索记录吗?")//这里是中间显示的具体信息
                    .setPositiveButton("确定",(dialog, which) -> {
                        String searchKey = ((TextView) view.findViewById(R.id.search_key)).getText().toString();

                        try {
                            mSearchHistoryDB.delete(DataBaseHistorySearch.TABLE_NAME, DataBaseHistorySearch.DB_COLUMN_KEY + " = ?", new String[] {searchKey});
                            //删除成功，重新展示搜索历史
                            showSearchHistory();
                        } catch (Exception e) {
                            XLog.e("ERROR: delete database error");
                            GoUtils.DisplayToast(MainActivity.this,getResources().getString(R.string.history_delete_error));
                        }
                    })
                    .setNegativeButton("取消",
                            (dialog, which) -> {
                            })
                    .show();
            return true;
        });
        //设置搜索建议返回值监听
        mSuggestionSearch = SuggestionSearch.newInstance();
        mSuggestionSearch.setOnGetSuggestionResultListener(suggestionResult -> {
            if (suggestionResult == null || suggestionResult.getAllSuggestions() == null) {
                GoUtils.DisplayToast(this,getResources().getString(R.string.app_search_null));
            } else {
                List<Map<String, Object>> data = getMapList(suggestionResult);
                mSearchList.setAdapter(buildPoiAdapter(MainActivity.this, data));
                // mSearchList.setVisibility(View.VISIBLE);
                mSearchLayout.setVisibility(View.VISIBLE);
            }
        });
    }

    @NonNull
    public static List<Map<String, Object>> getMapList(SuggestionResult suggestionResult) {
        List<Map<String, Object>> data = new ArrayList<>();
        int retCnt = suggestionResult.getAllSuggestions().size();

        for (int i = 0; i < retCnt; i++) {
            SuggestionResult.SuggestionInfo info = suggestionResult.getAllSuggestions().get(i);
            if (info.pt == null) {
                continue;
            }

            Map<String, Object> poiItem = new HashMap<>();
            poiItem.put(POI_NAME, info.key);
            poiItem.put(POI_ADDRESS, info.city + " " + info.district);
            poiItem.put(POI_LONGITUDE, String.valueOf(info.pt.longitude));
            poiItem.put(POI_LATITUDE, String.valueOf(info.pt.latitude));
            data.add(poiItem);
        }
        return data;
    }

    // 构造搜索建议列表适配器（消除 MainActivity 与 JoyStick 中的重复代码）
    @NonNull
    public static SimpleAdapter buildPoiAdapter(Context context, List<Map<String, Object>> data) {
        return new SimpleAdapter(
                context,
                data,
                R.layout.search_poi_item,
                new String[] {POI_NAME, POI_ADDRESS, POI_LONGITUDE, POI_LATITUDE}, // 与下面数组元素要一一对应
                new int[] {R.id.poi_name, R.id.poi_address, R.id.poi_longitude, R.id.poi_latitude});
    }







}
