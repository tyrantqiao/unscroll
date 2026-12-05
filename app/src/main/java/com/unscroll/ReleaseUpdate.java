package com.unscroll;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class ReleaseUpdate {
    private static final String RELEASES = "https://github.com/tyrantqiao/unscroll/releases";
    private static final String LATEST = "https://api.github.com/repos/tyrantqiao/unscroll/releases/latest";
    private static final Pattern VERSION = Pattern.compile("v?([0-9]{1,9})\\.([0-9]{1,9})\\.([0-9]{1,9})");
    private static final int MAX_RESPONSE_BYTES = 512 * 1024;

    final String version;
    final String releasePage;
    final String apkUrl;

    private ReleaseUpdate(String version, String releasePage, String apkUrl) {
        this.version = version;
        this.releasePage = releasePage;
        this.apkUrl = apkUrl;
    }

    static ReleaseUpdate latest() throws IOException, JSONException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(LATEST).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            int status = connection.getResponseCode();
            if (status == 404) return null;
            if (status != 200) throw new IOException("Release request failed: " + status);
            try (InputStream stream = connection.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    if (body.size() + count > MAX_RESPONSE_BYTES) throw new IOException("Release response too large");
                    body.write(buffer, 0, count);
                }
                return parse(new JSONObject(new String(body.toByteArray(), StandardCharsets.UTF_8)));
            }
        } finally {
            connection.disconnect();
        }
    }

    private static ReleaseUpdate parse(JSONObject release) throws JSONException {
        if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null;
        String tag = release.getString("tag_name");
        if (!VERSION.matcher(tag).matches()) throw new JSONException("Unsupported release tag");
        String version = tag.startsWith("v") ? tag.substring(1) : tag;
        String apkName = "unscroll-" + version + "-release.apk";
        String expectedUrl = RELEASES + "/download/" + tag + "/" + apkName;
        JSONArray assets = release.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                if ("uploaded".equals(asset.optString("state")) && apkName.equals(asset.optString("name"))
                        && expectedUrl.equals(asset.optString("browser_download_url"))) {
                    return new ReleaseUpdate(version, RELEASES + "/tag/" + tag, expectedUrl);
                }
            }
        }
        return new ReleaseUpdate(version, RELEASES + "/tag/" + tag, null);
    }

    static int compareVersions(String left, String right) {
        Matcher a = VERSION.matcher(left);
        Matcher b = VERSION.matcher(right);
        if (!a.matches() || !b.matches()) throw new IllegalArgumentException("Unsupported version");
        for (int i = 1; i <= 3; i++) {
            int comparison = Integer.compare(Integer.parseInt(a.group(i)), Integer.parseInt(b.group(i)));
            if (comparison != 0) return comparison;
        }
        return 0;
    }
}
