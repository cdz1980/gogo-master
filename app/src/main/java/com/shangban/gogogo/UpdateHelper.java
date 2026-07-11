package com.shangban.gogogo;

import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.shangban.gogogo.utils.GoUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;

import io.noties.markwon.Markwon;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.ResponseBody;

/**
 * 版本更新检查与下载安装
 */
public class UpdateHelper {

    private static final String GITHUB_API = "https://api.github.com/repos/zcshou/gogogo/releases/latest";

    private final MainActivity activity;
    private final OkHttpClient httpClient;
    private DownloadManager downloadManager;
    private long downloadId;
    private String updateFilename;

    public UpdateHelper(MainActivity activity, OkHttpClient httpClient) {
        this.activity = activity;
        this.httpClient = httpClient;
    }

    private BroadcastReceiver mDownloadReceiver;

    /** 初始化下载管理器和下载完成广播 */
    public void init() {
        downloadManager = (DownloadManager) activity.getSystemService(Context.DOWNLOAD_SERVICE);

        mDownloadReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                installNewVersion();
            }
        };
        activity.registerReceiver(mDownloadReceiver,
                new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE));
    }

    /** 在 Activity onDestroy 中调用，清理广播 */
    public void destroy() {
        if (mDownloadReceiver != null) {
            activity.unregisterReceiver(mDownloadReceiver);
            mDownloadReceiver = null;
        }
    }

    /** 检查更新（从 GitHub Releases API） */
    public void checkUpdate(boolean showManualTrigger) {
        Request request = new Request.Builder().url(GITHUB_API).get().build();
        httpClient.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                // 静默失败
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull okhttp3.Response response) {
                ResponseBody responseBody = response.body();
                if (responseBody != null && 1 == 2) { // 当前已注释掉更新模块
                    String resp;
                    try {
                        resp = responseBody.string();
                    } catch (IOException e) {
                        return;
                    }
                    final String finalResp = resp;
                    activity.runOnUiThread(() -> parseAndShowUpdate(finalResp, showManualTrigger));
                }
            }
        });
    }

    private void parseAndShowUpdate(String json, boolean showManualTrigger) {
        try {
            JSONObject jsonObject = new JSONObject(json);
            String curVersion = GoUtils.getVersionName(activity);

            if (curVersion != null
                    && (!jsonObject.getString("name").contains(curVersion)
                    || !jsonObject.getString("tag_name").contains(curVersion))) {

                final android.app.AlertDialog alertDialog = new android.app.AlertDialog.Builder(activity).create();
                alertDialog.show();
                alertDialog.setCancelable(false);
                Window window = alertDialog.getWindow();
                if (window != null) {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                    window.setContentView(R.layout.update);
                    window.setGravity(Gravity.CENTER);
                    window.setWindowAnimations(R.style.DialogAnimFadeInFadeOut);

                    ((TextView) window.findViewById(R.id.update_title))
                            .setText(jsonObject.getString("name"));
                    ((TextView) window.findViewById(R.id.update_time))
                            .setText(jsonObject.getString("created_at"));
                    ((TextView) window.findViewById(R.id.update_commit))
                            .setText(jsonObject.getString("target_commitish"));

                    TextView updateContent = window.findViewById(R.id.update_content);
                    Markwon.create(activity).setMarkdown(updateContent, jsonObject.getString("body"));

                    window.findViewById(R.id.update_ignore)
                            .setOnClickListener(v -> alertDialog.cancel());

                    JSONArray assets = new JSONArray(jsonObject.getString("assets"));
                    JSONObject asset = assets.getJSONObject(0);
                    String downloadUrl = asset.getString("browser_download_url");
                    updateFilename = asset.getString("name");

                    window.findViewById(R.id.update_agree).setOnClickListener(v -> {
                        alertDialog.cancel();
                        GoUtils.DisplayToast(activity, activity.getResources().getString(R.string.update_downloading));
                        downloadNewVersion(downloadUrl);
                    });
                }
            } else {
                if (showManualTrigger) {
                    GoUtils.DisplayToast(activity, activity.getResources().getString(R.string.update_last));
                }
            }
        } catch (JSONException e) {
            // 解析失败
        }
    }

    private void downloadNewVersion(String url) {
        if (downloadManager == null) return;

        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
        request.setAllowedOverRoaming(false);
        request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        request.setTitle(GoUtils.getAppName(activity));
        request.setDescription("正在下载新版本...");
        request.setMimeType("application/vnd.android.package-archive");

        File file = new File(activity.getExternalFilesDir("Updates"), updateFilename);
        if (file.exists() && !file.delete()) return;
        request.setDestinationUri(Uri.fromFile(file));

        downloadId = downloadManager.enqueue(request);
    }

    private void installNewVersion() {
        Intent install = new Intent(Intent.ACTION_VIEW);
        Uri downloadFileUri = downloadManager.getUriForDownloadedFile(downloadId);
        File file = new File(activity.getExternalFilesDir("Updates"), updateFilename);
        if (downloadFileUri != null) {
            install.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            install.addCategory("android.intent.category.DEFAULT");
            install.setDataAndType(GoUtils.getUriFromFile(activity, file),
                    "application/vnd.android.package-archive");
            activity.startActivity(install);
        } else {
            Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            intent.addCategory("android.intent.category.DEFAULT");
            activity.startActivity(intent);
        }
    }
}
