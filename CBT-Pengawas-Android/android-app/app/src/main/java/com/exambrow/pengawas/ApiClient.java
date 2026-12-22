package com.exambrow.pengawas;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public final class ApiClient {
    public static final class HttpResult {
        public final int code;
        public final String body;
        public final String error;

        public HttpResult(int code, String body, String error) {
            this.code = code;
            this.body = body;
            this.error = error;
        }

        public boolean isOk() {
            return code >= 200 && code < 300 && error == null;
        }
    }

    public static HttpResult get(String baseUrl, String path, String authToken) {
        return request("GET", baseUrl + path, null, authToken);
    }

    public static HttpResult postJson(String baseUrl, String path, String jsonBody, String authToken) {
        return request("POST", baseUrl + path, jsonBody == null ? "{}" : jsonBody, authToken);
    }

    private static HttpResult request(String method, String fullUrl, String body, String authToken) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(fullUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(7000);
            conn.setReadTimeout(9000);
            conn.setUseCaches(false);
            conn.setRequestProperty("Accept", "application/json");
            if (authToken != null && !authToken.isEmpty()) {
                conn.setRequestProperty("X-ExamBrow-Auth", authToken);
            }
            if ("POST".equals(method)) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(bytes);
                }
            }

            int status = conn.getResponseCode();
            InputStream is = (status >= 200 && status < 400) ? conn.getInputStream() : conn.getErrorStream();
            StringBuilder sb = new StringBuilder();
            if (is != null) {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                }
            }
            return new HttpResult(status, sb.toString(), null);
        } catch (Exception e) {
            return new HttpResult(-1, "", e.getMessage() == null ? "Gagal terhubung ke server" : e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}