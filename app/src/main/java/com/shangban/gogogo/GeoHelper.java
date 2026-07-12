package com.shangban.gogogo;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.List;

/**
 * IP 归属地查询工具
 * 使用 ip-api.com 的批量/单个查询 API
 */
public class GeoHelper {

    private static final String IP_API_BASE = "https://ip-api.com/";
    private static final String IP_API_FIELDS = "query,country,countryCode,regionName,city";
    private static final int CONNECT_TIMEOUT_MS = 8000;
    private static final int READ_TIMEOUT_MS = 5000;

    public static class GeoInfo {
        public String country, countryCode, regionName, city;
    }

    /** 批量查询 IP 归属地（最多 100 个/批），返回 IP -> GeoInfo 映射 */
    public static HashMap<String, GeoInfo> batchQuery(List<String> ipList) throws Exception {
        Gson gson = new Gson();
        String jsonInput = gson.toJson(ipList);

        URL url = new URL(IP_API_BASE + "batch?fields=" + IP_API_FIELDS);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(CONNECT_TIMEOUT_MS);
        conn.setDoOutput(true);
        OutputStreamWriter writer = new OutputStreamWriter(conn.getOutputStream());
        writer.write(jsonInput); writer.flush(); writer.close();

        int httpCode = conn.getResponseCode();
        if (httpCode != 200) return new HashMap<>();

        BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
        StringBuilder response = new StringBuilder();
        String line; while ((line = reader.readLine()) != null) response.append(line);
        reader.close();

        JsonObject[] results = gson.fromJson(response.toString(), JsonObject[].class);
        HashMap<String, GeoInfo> map = new HashMap<>();
        if (results != null) {
            for (JsonObject obj : results) {
                GeoInfo info = parseGeoInfo(obj);
                String q = safeGet(obj, "query");
                if (q != null) map.put(q, info);
            }
        }
        return map;
    }

    /** 单个 IP 查询（兜底用） */
    public static GeoInfo singleQuery(String ip) throws Exception {
        URL url = new URL(IP_API_BASE + "json/" + ip + "?fields=" + IP_API_FIELDS);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(READ_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);

        int httpCode = conn.getResponseCode();
        if (httpCode != 200) return null;

        BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
        String json = reader.readLine();
        reader.close();

        JsonObject obj = new Gson().fromJson(json, JsonObject.class);
        if (obj == null) return null;

        return parseGeoInfo(obj);
    }

    // 从 JsonObject 解析 GeoInfo（消除 batchQuery 与 singleQuery 的重复字段提取）
    private static GeoInfo parseGeoInfo(JsonObject obj) {
        GeoInfo info = new GeoInfo();
        info.country = safeGet(obj, "country");
        info.countryCode = safeGet(obj, "countryCode");
        info.regionName = safeGet(obj, "regionName");
        info.city = safeGet(obj, "city");
        return info;
    }

    private static String safeGet(JsonObject obj, String key) {
        try {
            if (obj.has(key) && !obj.get(key).isJsonNull()) {
                String val = obj.get(key).getAsString();
                return val.isEmpty() ? null : val;
            }
        } catch (Exception ignored) {}
        return null;
    }
}
