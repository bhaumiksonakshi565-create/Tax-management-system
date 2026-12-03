import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/* Small web server using only the JDK. No external libraries needed. */
public class Server {
    static final TaxService service = new TaxService();
    static final Map<String, User> sessions = new HashMap<>(); // login token -> user

    public static void main(String[] args) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 8080), 0);
        server.createContext("/", Server::page);
        server.createContext("/api/", Server::api);
        server.start(); // default executor handles one request at a time
        System.out.println("Server running. Open http://localhost:8080 in your browser.");
    }

    static void page(HttpExchange ex) throws IOException {
        send(ex, 200, "text/html", Files.readAllBytes(Paths.get("web/index.html")));
    }

    static void api(HttpExchange ex) throws IOException {
        String action = ex.getRequestURI().getPath().substring("/api/".length());
        String json;
        try {
            if (!ex.getRequestMethod().equals("POST")) throw TaxService.error("Use POST");
            Map<String, String> in = readForm(ex);
            String token = ex.getRequestHeaders().getFirst("X-Token");
            Object result = handle(action, in, token);
            json = "{\"ok\":true,\"result\":" + toJson(result) + "}";
        } catch (IllegalArgumentException e) {   // expected errors (bad input etc.)
            json = "{\"ok\":false,\"result\":" + toJson(e.getMessage()) + "}";
        } catch (Exception e) {                  // unexpected errors
            e.printStackTrace();
            json = "{\"ok\":false,\"result\":\"Server error\"}";
        }
        send(ex, 200, "application/json", json.getBytes(StandardCharsets.UTF_8));
    }

    static Object handle(String action, Map<String, String> in, String token) {
        if (action.equals("register")) return service.register(in);
        if (action.equals("login")) {
            User u = service.login(in);
            String newToken = UUID.randomUUID().toString();
            sessions.put(newToken, u);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("token", newToken);
            m.put("name", u.name);
            m.put("role", u.role);
            return m;
        }
        User me = token == null ? null : sessions.get(token);
        if (me == null) throw TaxService.error("Please log in first");
        switch (action) {
            case "logout":         sessions.remove(token); return "Logged out";
            case "addProperty":    return service.addProperty(me, in);
            case "viewProperty":   return service.viewProperty(me, in.getOrDefault("propertyId", "").trim());
            case "updateProperty": return service.updateProperty(me, in);
            case "calculateTax":   return service.calculateTax(me, in);
            case "generateBill":   return service.generateBill(me, in);
            case "bills":          return service.bills(me);
            case "arrears":        return service.arrears(me);
            case "pay":            return service.pay(me, in);
            case "verify":         return service.verify(me, in);
            case "search":         return service.search(me, in.getOrDefault("query", ""));
            case "reminders":      return service.sendReminders(me);
            case "notifications":  return service.notifications(me);
            case "report":         return service.report(me, in);
            default: throw TaxService.error("Unknown action");
        }
    }

    // Reads data sent as key=value&key=value
    static Map<String, String> readForm(HttpExchange ex) throws IOException {
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Map<String, String> map = new HashMap<>();
        for (String pair : body.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2) map.put(URLDecoder.decode(kv[0], "UTF-8"), URLDecoder.decode(kv[1], "UTF-8"));
        }
        return map;
    }

    // Tiny JSON writer for text, numbers, maps and lists
    static String toJson(Object o) {
        if (o instanceof Number) return o.toString();
        if (o instanceof Map) {
            StringJoiner j = new StringJoiner(",", "{", "}");
            ((Map<?, ?>) o).forEach((k, v) -> j.add(toJson(k) + ":" + toJson(v)));
            return j.toString();
        }
        if (o instanceof List) {
            StringJoiner j = new StringJoiner(",", "[", "]");
            for (Object item : (List<?>) o) j.add(toJson(item));
            return j.toString();
        }
        StringBuilder s = new StringBuilder("\"");
        for (char c : String.valueOf(o).toCharArray()) {
            if (c == '"' || c == '\\') s.append('\\').append(c);
            else if (c < 32) s.append(String.format("\\u%04x", (int) c));
            else s.append(c);
        }
        return s.append('"').toString();
    }

    static void send(HttpExchange ex, int code, String type, byte[] data) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        ex.sendResponseHeaders(code, data.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(data);
        }
    }
}
