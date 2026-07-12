package com.shangban.gogogo.autoclick;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.preference.PreferenceManager;
import com.shangban.gogogo.R;

public class AutoClickSettingsActivity extends AppCompatActivity {
    // 瞄准器大小
    private SeekBar sbIndicatorSize;
    private TextView tvIndicatorSizeVal;
    private EditText etIndicatorSize;
    // 点击周期
    private SeekBar sbClickInterval;
    private TextView tvClickIntervalVal;
    private EditText etClickInterval;
    // 每秒点击次数
    private SeekBar sbClicksPerSecond;
    private TextView tvClicksPerSecondVal;
    private EditText etClicksPerSecond;
    // 触摸时长
    private SeekBar sbTouchDuration;
    private TextView tvTouchDurationVal;
    private EditText etTouchDuration;
    // 随机偏移
    private SeekBar sbRandomOffset;
    private TextView tvRandomOffsetVal;
    private EditText etRandomOffset;
    // 滑动持续时间
    private SeekBar sbSwipeDuration;
    private TextView tvSwipeDurationVal;
    private EditText etSwipeDuration;
    // 坐标偏移
    private SeekBar sbOffsetX;
    private TextView tvOffsetXVal;
    private EditText etOffsetX;
    private SeekBar sbOffsetY;
    private TextView tvOffsetYVal;
    private EditText etOffsetY;
    // 执行次数
    private EditText etExecuteCount;
    // 跳过广告
    private android.widget.Switch swSkipAd;

    private android.content.SharedPreferences prefs;
    private ClickSequenceManager sequenceManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_auto_click_settings);

        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        sequenceManager = new ClickSequenceManager(this);

        initViews();
        loadSettings();
        setupListeners();

        findViewById(R.id.btn_save).setOnClickListener(v -> saveSettings());
        findViewById(R.id.btn_cancel).setOnClickListener(v -> finish());
    }

    private void initViews() {
        Button btnMultiPoint = findViewById(R.id.btn_multi_point);
        btnMultiPoint.setOnClickListener(v -> {
            Intent intent = new Intent(this, GroupListActivity.class);
            startActivity(intent);
        });
        sbIndicatorSize = findViewById(R.id.sb_indicator_size);
        tvIndicatorSizeVal = findViewById(R.id.tv_indicator_size_val);
        etIndicatorSize = findViewById(R.id.et_indicator_size);

        sbClickInterval = findViewById(R.id.sb_click_interval);
        tvClickIntervalVal = findViewById(R.id.tv_click_interval_val);
        etClickInterval = findViewById(R.id.et_click_interval);

        sbClicksPerSecond = findViewById(R.id.sb_clicks_per_second);
        tvClicksPerSecondVal = findViewById(R.id.tv_clicks_per_second_val);
        etClicksPerSecond = findViewById(R.id.et_clicks_per_second);

        sbTouchDuration = findViewById(R.id.sb_touch_duration);
        tvTouchDurationVal = findViewById(R.id.tv_touch_duration_val);
        etTouchDuration = findViewById(R.id.et_touch_duration);

        sbRandomOffset = findViewById(R.id.sb_random_offset);
        tvRandomOffsetVal = findViewById(R.id.tv_random_offset_val);
        etRandomOffset = findViewById(R.id.et_random_offset);

        sbSwipeDuration = findViewById(R.id.sb_swipe_duration);
        tvSwipeDurationVal = findViewById(R.id.tv_swipe_duration_val);
        etSwipeDuration = findViewById(R.id.et_swipe_duration);

        sbOffsetX = findViewById(R.id.sb_offset_x);
        tvOffsetXVal = findViewById(R.id.tv_offset_x_val);
        etOffsetX = findViewById(R.id.et_offset_x);

        sbOffsetY = findViewById(R.id.sb_offset_y);
        tvOffsetYVal = findViewById(R.id.tv_offset_y_val);
        etOffsetY = findViewById(R.id.et_offset_y);

        etExecuteCount = findViewById(R.id.et_execute_count);
        swSkipAd = findViewById(R.id.sw_skip_ad);
    }

    private void loadSettings() {
        applySetting(sbIndicatorSize, tvIndicatorSizeVal, etIndicatorSize, "indicator_size", 80, "px");
        applySetting(sbClickInterval, tvClickIntervalVal, etClickInterval, "click_interval", 50, "ms");
        applySetting(sbClicksPerSecond, tvClicksPerSecondVal, etClicksPerSecond, "clicks_per_second", 20, "次/秒");
        applySetting(sbTouchDuration, tvTouchDurationVal, etTouchDuration, "touch_duration", 50, "ms");
        applySetting(sbRandomOffset, tvRandomOffsetVal, etRandomOffset, "random_offset", 5, "px");
        applySetting(sbSwipeDuration, tvSwipeDurationVal, etSwipeDuration, "swipe_duration", 300, "ms");

        int offsetX = prefs.getInt("manual_offset_x", 0);
        int offsetY = prefs.getInt("manual_offset_y", 0);
        sbOffsetX.setProgress(offsetX + 300);
        sbOffsetY.setProgress(offsetY + 300);
        tvOffsetXVal.setText(String.valueOf(offsetX));
        tvOffsetYVal.setText(String.valueOf(offsetY));
        etOffsetX.setText(String.valueOf(offsetX));
        etOffsetY.setText(String.valueOf(offsetY));

        int executeCount = sequenceManager.getExecuteCount();
        etExecuteCount.setText(String.valueOf(executeCount));

        // 跳过广告每次启动默认开，手动关闭只影响本次
        swSkipAd.setChecked(true);
    }

    private void applySetting(SeekBar sb, TextView valView, EditText editView, String key, int def, String unit) {
        int v = prefs.getInt(key, def);
        sb.setProgress(v);
        valView.setText(v + unit);
        editView.setText(String.valueOf(v));
    }

    private void setupListeners() {
        sbIndicatorSize.setOnSeekBarChangeListener(makeSeekListener(tvIndicatorSizeVal, etIndicatorSize, "px", 50,
                "com.shangban.gogogo.INDICATOR_SIZE_CHANGED", "indicator_size"));
        sbClickInterval.setOnSeekBarChangeListener(makeSeekListener(tvClickIntervalVal, etClickInterval, "ms", 1, null, null));
        sbClicksPerSecond.setOnSeekBarChangeListener(makeSeekListener(tvClicksPerSecondVal, etClicksPerSecond, "次/秒", 1, null, null));
        sbTouchDuration.setOnSeekBarChangeListener(makeSeekListener(tvTouchDurationVal, etTouchDuration, "ms", 10, null, null));
        sbRandomOffset.setOnSeekBarChangeListener(makeSeekListener(tvRandomOffsetVal, etRandomOffset, "px", 0, null, null));
        sbSwipeDuration.setOnSeekBarChangeListener(makeSeekListener(tvSwipeDurationVal, etSwipeDuration, "ms", 50, null, null));

        sbOffsetX.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int value = progress - 300;
                tvOffsetXVal.setText(String.valueOf(value));
                etOffsetX.setText(String.valueOf(value));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        sbOffsetY.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int value = progress - 300;
                tvOffsetYVal.setText(String.valueOf(value));
                etOffsetY.setText(String.valueOf(value));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
    }

    private SeekBar.OnSeekBarChangeListener makeSeekListener(TextView valView, EditText editView,
            String unit, int minValue, String broadcastAction, String broadcastExtra) {
        return new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int value = Math.max(minValue, progress);
                valView.setText(value + unit);
                editView.setText(String.valueOf(value));
                if (broadcastAction != null && broadcastExtra != null) {
                    Intent intent = new Intent(broadcastAction);
                    intent.putExtra(broadcastExtra, value);
                    LocalBroadcastManager.getInstance(getApplicationContext()).sendBroadcast(intent);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        };
    }

    private void saveSettings() {
        try {
            int indicatorSize = Integer.parseInt(etIndicatorSize.getText().toString());
            indicatorSize = Math.max(50, Math.min(150, indicatorSize));

            int clickInterval = Integer.parseInt(etClickInterval.getText().toString());
            clickInterval = Math.max(1, Math.min(200, clickInterval));

            int clicksPerSecond = Integer.parseInt(etClicksPerSecond.getText().toString());
            clicksPerSecond = Math.max(1, Math.min(500, clicksPerSecond));

            int touchDuration = Integer.parseInt(etTouchDuration.getText().toString());
            touchDuration = Math.max(10, Math.min(200, touchDuration));

            int randomOffset = Integer.parseInt(etRandomOffset.getText().toString());
            randomOffset = Math.max(0, Math.min(100, randomOffset));

            int swipeDuration = Integer.parseInt(etSwipeDuration.getText().toString());
            swipeDuration = Math.max(50, Math.min(2000, swipeDuration));

            int offsetX = Integer.parseInt(etOffsetX.getText().toString());
            int offsetY = Integer.parseInt(etOffsetY.getText().toString());

            int executeCount = Integer.parseInt(etExecuteCount.getText().toString());
            executeCount = Math.max(0, executeCount);

            prefs.edit()
                    .putInt("indicator_size", indicatorSize)
                    .putInt("click_interval", clickInterval)
                    .putInt("clicks_per_second", clicksPerSecond)
                    .putInt("touch_duration", touchDuration)
                    .putInt("random_offset", randomOffset)
                    .putInt("swipe_duration", swipeDuration)
                    .putInt("manual_offset_x", offsetX)
                    .putInt("manual_offset_y", offsetY)
                    .apply();

            // 跳过广告不保存到缓存的设置（每次启动默认开），通过广播实时通知服务
            Intent skipIntent = new Intent("com.shangban.gogogo.SKIP_AD_TOGGLE");
            skipIntent.putExtra("skip_ad_enabled", swSkipAd.isChecked());
            sendBroadcast(skipIntent);

            sequenceManager.setExecuteCount(executeCount);

            Intent intent = new Intent("com.shangban.gogogo.SETTINGS_CHANGED");
            LocalBroadcastManager.getInstance(this).sendBroadcast(intent);

            Toast.makeText(this, "设置已保存", Toast.LENGTH_SHORT).show();
            finish();
        } catch (NumberFormatException e) {
            Toast.makeText(this, "请输入有效的数字", Toast.LENGTH_SHORT).show();
        }
    }
}