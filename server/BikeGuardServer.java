import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BikeGuard AI - Java 21 HttpServer + MySQL JDBC Backend.
 * Preserves POST /sensor for ESP32 and exposes read-only REST endpoints
 * (/api/latest, /api/history, /api/status) with CORS for GitHub Pages.
 */
public class BikeGuardServer {

    private static final int PORT = Integer.parseInt(
        System.getenv().getOrDefault("SERVER_PORT", "8080")
    );
    private static final String DB_URL = System.getenv().getOrDefault(
        "DB_URL",
        "jdbc:mysql://localhost:3306/bikeguard?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
    );
    private static final String DB_USER = System.getenv().getOrDefault("DB_USER", "root");
    private static final String DB_PASSWORD = System.getenv().getOrDefault("DB_PASSWORD", "");

    private static final String ALLOWED_GH_PAGES_ORIGIN = "https://yashdabog.github.io";

    public static void main(String[] args) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
        server.setExecutor(Executors.newFixedThreadPool(8));

        server.createContext("/sensor", BikeGuardServer::handlePostSensor);
        server.createContext("/api/latest", BikeGuardServer::handleGetLatest);
        server.createContext("/api/history", BikeGuardServer::handleGetHistory);
        server.createContext("/api/status", BikeGuardServer::handleGetStatus);

        server.start();
        System.out.println("[BikeGuard] Java HTTP Server running on port " + PORT);
        System.out.println("[BikeGuard] Endpoints: POST /sensor, GET /api/latest, GET /api/history, GET /api/status");
    }

    // ==================== ENDPOINTS ====================

    private static void handlePostSensor(HttpExchange exchange) throws IOException {
        if (handleCorsPreflight(exchange)) return;
        addCorsHeaders(exchange);

        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }

        String body = readBody(exchange.getRequestBody());
        if (body.isBlank()) {
            sendJson(exchange, 400, "{\"error\":\"Empty request body\"}");
            return;
        }

        try {
            Boolean buzzer = extractBoolean(body, "buzzer");
            String fuelStatus = extractString(body, "fuel_status");
            if (fuelStatus == null) {
                fuelStatus = extractString(body, "fuel");
            }

            if (Boolean.TRUE.equals(buzzer)) {
                fuelStatus = "LOW";
            } else if (fuelStatus == null) {
                Double fuelNum = extractDouble(body, "fuel");
                if (fuelNum != null) {
                    fuelStatus = fuelNum < 15.0 ? "LOW" : "NORMAL";
                } else {
                    fuelStatus = "NORMAL";
                }
            } else {
                fuelStatus = fuelStatus.trim().toUpperCase();
            }

            Double temp = extractDouble(body, "temperature");
            if (temp == null) temp = extractDouble(body, "temp");
            if (temp == null) {
                sendJson(exchange, 400, "{\"error\":\"Missing temperature\"}");
                return;
            }

            Double lat = extractDouble(body, "latitude");
            if (lat == null) lat = extractDouble(body, "lat");
            if (lat == null) lat = 0.0;

            Double lng = extractDouble(body, "longitude");
            if (lng == null) lng = extractDouble(body, "lng");
            if (lng == null) lng = 0.0;

            String gpsStatus = extractString(body, "gps_status");
            if (gpsStatus == null) {
                gpsStatus = (lat != 0.0 || lng != 0.0) ? "FIX" : "NO_FIX";
            }

            String sql = "INSERT INTO sensor_readings (fuel_status, temperature, latitude, longitude, gps_status) VALUES (?, ?, ?, ?, ?)";
            try (Connection conn = getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, fuelStatus);
                ps.setDouble(2, temp);
                ps.setDouble(3, lat);
                ps.setDouble(4, lng);
                ps.setString(5, gpsStatus);
                ps.executeUpdate();
            }

            sendJson(exchange, 201, "{\"status\":\"ok\"}");
        } catch (SQLException e) {
            System.err.println("[BikeGuard] DB insert error: " + e.getMessage());
            sendJson(exchange, 500, "{\"error\":\"Database insert failed\"}");
        } catch (Exception e) {
            sendJson(exchange, 400, "{\"error\":\"Invalid JSON payload\"}");
        }
    }

    private static void handleGetLatest(HttpExchange exchange) throws IOException {
        if (handleCorsPreflight(exchange)) return;
        addCorsHeaders(exchange);

        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }

        String sql = "SELECT id, fuel_status, temperature, latitude, longitude, gps_status, created_at " +
                     "FROM sensor_readings ORDER BY id DESC LIMIT 1";

        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            if (rs.next()) {
                sendJson(exchange, 200, rowToJson(rs));
            } else {
                sendJson(exchange, 200, "{\"empty\":true}");
            }
        } catch (SQLException e) {
            System.err.println("[BikeGuard] DB query error (/api/latest): " + e.getMessage());
            sendJson(exchange, 500, "{\"error\":\"Database query failed\"}");
        }
    }

    private static void handleGetHistory(HttpExchange exchange) throws IOException {
        if (handleCorsPreflight(exchange)) return;
        addCorsHeaders(exchange);

        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }

        int limit = parseLimitParam(exchange.getRequestURI().getQuery(), 30);
        String sql = "SELECT id, fuel_status, temperature, latitude, longitude, gps_status, created_at " +
                     "FROM (SELECT id, fuel_status, temperature, latitude, longitude, gps_status, created_at " +
                     "FROM sensor_readings ORDER BY id DESC LIMIT ?) sub ORDER BY id ASC";

        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                List<String> items = new ArrayList<>();
                while (rs.next()) {
                    items.add(rowToJson(rs));
                }
                sendJson(exchange, 200, "[" + String.join(",", items) + "]");
            }
        } catch (SQLException e) {
            System.err.println("[BikeGuard] DB query error (/api/history): " + e.getMessage());
            sendJson(exchange, 500, "{\"error\":\"Database query failed\"}");
        }
    }

    private static void handleGetStatus(HttpExchange exchange) throws IOException {
        if (handleCorsPreflight(exchange)) return;
        addCorsHeaders(exchange);

        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }

        String sql = "SELECT COUNT(*) AS total, MAX(created_at) AS latest_at FROM sensor_readings";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            long total = 0;
            String latestAt = null;
            if (rs.next()) {
                total = rs.getLong("total");
                Timestamp ts = rs.getTimestamp("latest_at");
                if (ts != null) {
                    latestAt = ts.toInstant().toString();
                }
            }

            String json = String.format(
                "{\"server\":\"online\",\"database\":\"connected\",\"total_readings\":%d,\"latest_at\":%s}",
                total,
                latestAt == null ? "null" : "\"" + escapeJson(latestAt) + "\""
            );
            sendJson(exchange, 200, json);
        } catch (SQLException e) {
            System.err.println("[BikeGuard] DB status error: " + e.getMessage());
            sendJson(exchange, 503, "{\"server\":\"online\",\"database\":\"disconnected\"}");
        }
    }

    // ==================== HELPERS ====================

    private static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(DB_URL, DB_USER, DB_PASSWORD);
    }

    private static boolean handleCorsPreflight(HttpExchange exchange) throws IOException {
        if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            addCorsHeaders(exchange);
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return true;
        }
        return false;
    }

    private static void addCorsHeaders(HttpExchange exchange) {
        Headers respHeaders = exchange.getResponseHeaders();
        String origin = exchange.getRequestHeaders().getFirst("Origin");

        if (origin != null && (origin.equals(ALLOWED_GH_PAGES_ORIGIN)
                || origin.startsWith("http://localhost")
                || origin.startsWith("http://127.0.0.1"))) {
            respHeaders.set("Access-Control-Allow-Origin", origin);
        } else {
            respHeaders.set("Access-Control-Allow-Origin", ALLOWED_GH_PAGES_ORIGIN);
        }
        respHeaders.set("Vary", "Origin");
        respHeaders.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        respHeaders.set("Access-Control-Allow-Headers", "Content-Type");
    }

    private static void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String readBody(InputStream is) throws IOException {
        return new String(is.readAllBytes(), StandardCharsets.UTF_8);
    }

    private static String rowToJson(ResultSet rs) throws SQLException {
        long id = rs.getLong("id");
        String fuelStatus = rs.getString("fuel_status");
        double temp = rs.getDouble("temperature");
        double lat = rs.getDouble("latitude");
        double lng = rs.getDouble("longitude");
        String gpsStatus = rs.getString("gps_status");
        Timestamp ts = rs.getTimestamp("created_at");
        String createdAt = ts != null ? ts.toInstant().toString() : "";

        return String.format(
            "{\"id\":%d,\"fuel_status\":\"%s\",\"temperature\":%.2f,\"latitude\":%.6f,\"longitude\":%.6f,\"gps_status\":\"%s\",\"created_at\":\"%s\"}",
            id,
            escapeJson(fuelStatus != null ? fuelStatus : "NORMAL"),
            temp,
            lat,
            lng,
            escapeJson(gpsStatus != null ? gpsStatus : "UNKNOWN"),
            escapeJson(createdAt)
        );
    }

    private static int parseLimitParam(String query, int defaultLimit) {
        if (query == null) return defaultLimit;
        for (String param : query.split("&")) {
            String[] kv = param.split("=", 2);
            if (kv.length == 2 && "limit".equals(kv[0])) {
                try {
                    int val = Integer.parseInt(kv[1]);
                    return Math.max(1, Math.min(100, val));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return defaultLimit;
    }

    private static Double extractDouble(String json, String key) {
        Pattern p = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)");
        Matcher m = p.matcher(json);
        return m.find() ? Double.parseDouble(m.group(1)) : null;
    }

    private static String extractString(String json, String key) {
        Pattern p = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"([^\"]*)\"");
        Matcher m = p.matcher(json);
        return m.find() ? m.group(1) : null;
    }

    private static Boolean extractBoolean(String json, String key) {
        Pattern p = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*(true|false|1|0|\"true\"|\"false\")", Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(json);
        if (!m.find()) return null;
        String val = m.group(1).replace("\"", "").toLowerCase();
        return "true".equals(val) || "1".equals(val);
    }

    private static String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
