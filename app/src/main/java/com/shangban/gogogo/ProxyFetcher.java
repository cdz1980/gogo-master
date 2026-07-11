package com.shangban.gogogo;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URL;
import java.net.URLConnection;
import java.util.HashSet;

/**
 * 代理列表获取工具
 * 提供从免费代理源获取 HTTP 代理列表的静态方法
 */
public class ProxyFetcher {

    public static final String[] API_URLS = {
            "https://raw.githubusercontent.com/TheSpeedX/SOCKS-List/master/http.txt",
            "https://raw.githubusercontent.com/ShiftyTR/Proxy-List/master/http.txt",
            "https://raw.githubusercontent.com/hendrikbgr/Free-Proxy-Repository/master/http.txt",
            "https://api.proxyscrape.com/v2/?request=displayproxies&protocol=http&timeout=5000&country=CN",
            "https://api.openproxylist.xyz/http.txt"
    };

    /** 从指定源获取代理列表（同步方法，在异步线程中调用） */
    public static HashSet<String> fetchFromSource(int sourceIndex) {
        HashSet<String> result = new HashSet<>();
        try {
            URL url = new URL(API_URLS[sourceIndex]);
            URLConnection conn = url.openConnection();
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()));
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty() && line.contains(":") && !line.startsWith("{") && !line.startsWith("["))
                    result.add(line);
            }
            br.close();
        } catch (Exception ignored) {}
        return result;
    }
}
