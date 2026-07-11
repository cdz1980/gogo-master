package com.shangban.gogogo;

import com.google.gson.annotations.SerializedName;

/**
 * 代理条目数据模型
 */
public class ProxyEntry {
    public String ip;
    public int port;

    @SerializedName("country")
    public String country;

    @SerializedName("country_code")
    public String countryCode;

    @SerializedName("province")
    public String province;

    @SerializedName("city")
    public String city;

    @SerializedName("tested")
    public boolean tested;       // 是否已测试

    @SerializedName("working")
    public boolean working;      // 是否可用（仅当 tested=true 时有意义）

    public ProxyEntry() {}

    public ProxyEntry(String ip, int port) {
        this.ip = ip;
        this.port = port;
        this.tested = false;
        this.working = false;
    }

    public String getAddress() {
        return ip + ":" + port;
    }

    /** 获取归属地显示文本 */
    public String getGeoText() {
        StringBuilder sb = new StringBuilder();
        if (country != null && !country.isEmpty()) {
            sb.append(country);
        }
        if (province != null && !province.isEmpty()) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(province);
        }
        if (city != null && !city.isEmpty()) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(city);
        }
        return sb.length() > 0 ? sb.toString() : "未知归属地";
    }

    /** 获取状态符号 */
    public String getStatusSymbol() {
        if (!tested) return "⏳";
        return working ? "✅" : "❌";
    }

    /** 判断是否是中国 IP */
    public boolean isChina() {
        return "CN".equalsIgnoreCase(countryCode);
    }

    /** 判断是否是成都 */
    public boolean isChengdu() {
        return "CN".equalsIgnoreCase(countryCode)
                && city != null
                && (city.contains("成都") || city.contains("Chengdu"));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ProxyEntry that = (ProxyEntry) o;
        return port == that.port && ip.equals(that.ip);
    }

    @Override
    public int hashCode() {
        return (ip + ":" + port).hashCode();
    }
}
