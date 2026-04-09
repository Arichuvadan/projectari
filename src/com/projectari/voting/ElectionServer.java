package com.projectari.voting;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class ElectionServer {
    private static final int DEFAULT_PORT = 8080;

    private final DataStore dataStore;
    private final Path publicDirectory;

    public ElectionServer(DataStore dataStore, Path publicDirectory) {
        this.dataStore = dataStore;
        this.publicDirectory = publicDirectory;
    }

    public static void main(String[] args) throws IOException {
        Path basePath = Path.of("").toAbsolutePath();
        DataStore dataStore = new DataStore(basePath.resolve("data").resolve("election-store.ser"));
        ElectionServer electionServer = new ElectionServer(dataStore, basePath.resolve("public"));
        electionServer.start();
    }

    public void start() throws IOException {
        int port = configuredPort();
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        registerApiRoutes(server);
        server.createContext("/healthz", exchange ->
            withMethod(exchange, "GET", () -> sendText(exchange, 200, "ok")));
        server.createContext("/", new StaticHandler(publicDirectory));
        server.setExecutor(null);
        server.start();
        System.out.println("Election server running at http://localhost:" + port);
    }

    private int configuredPort() {
        String value = System.getenv("PORT");
        if (value == null || value.isBlank()) {
            return DEFAULT_PORT;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException exception) {
            return DEFAULT_PORT;
        }
    }

    private void registerApiRoutes(HttpServer server) {
        server.createContext("/api/summary", exchange ->
            withMethod(exchange, "GET", () -> sendJson(exchange, 200, summaryJson())));

        server.createContext("/api/voters", exchange -> {
            if ("GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 200, votersJson());
                return;
            }
            if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                Map<String, String> form = FormDataParser.parse(exchange);
                String message = dataStore.addVoter(
                    required(form, "name"),
                    requiredUpper(form, "voterId"),
                    requiredUpper(form, "identityNumber"),
                    required(form, "booth"),
                    requiredUpper(form, "fingerprint"),
                    required(form, "support"),
                    form.getOrDefault("notes", "")
                );
                if (message != null) {
                    sendJson(exchange, 400, errorJson(message));
                    return;
                }
                sendJson(exchange, 200, successJson("Voter saved successfully."));
                return;
            }
            methodNotAllowed(exchange);
        });

        server.createContext("/api/candidates", exchange -> {
            if ("GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 200, candidatesJson());
                return;
            }
            if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                Map<String, String> form = FormDataParser.parse(exchange);
                String message = dataStore.addCandidate(
                    required(form, "name"),
                    requiredUpper(form, "candidateId"),
                    required(form, "party"),
                    required(form, "symbol"),
                    required(form, "agenda")
                );
                if (message != null) {
                    sendJson(exchange, 400, errorJson(message));
                    return;
                }
                sendJson(exchange, 200, successJson("Candidate saved successfully."));
                return;
            }
            methodNotAllowed(exchange);
        });

        server.createContext("/api/verify", exchange ->
            withMethod(exchange, "POST", () -> {
                Map<String, String> form = FormDataParser.parse(exchange);
                DataStore.VerificationResult result = dataStore.verifyVoter(
                    requiredUpper(form, "voterId"),
                    requiredUpper(form, "fingerprint"),
                    required(form, "mode"),
                    form.getOrDefault("helperName", ""),
                    form.getOrDefault("helperRelation", "")
                );
                if (!result.success) {
                    sendJson(exchange, 400, errorJson(result.message));
                    return;
                }
                String response = "{"
                    + "\"success\":true,"
                    + JsonUtil.field("message", "Identity verified for " + result.voter.name + ". " + result.message) + ","
                    + "\"voter\":{"
                    + JsonUtil.field("name", result.voter.name) + ","
                    + JsonUtil.field("voterId", result.voter.voterId) + ","
                    + JsonUtil.field("support", result.voter.support)
                    + "}"
                    + "}";
                sendJson(exchange, 200, response);
            }));

        server.createContext("/api/votes", exchange ->
            withMethod(exchange, "POST", () -> {
                Map<String, String> form = FormDataParser.parse(exchange);
                DataStore.VoteResult result = dataStore.castVote(
                    requiredUpper(form, "voterId"),
                    requiredUpper(form, "fingerprint"),
                    requiredUpper(form, "candidateId"),
                    required(form, "mode"),
                    form.getOrDefault("helperName", ""),
                    form.getOrDefault("helperRelation", ""),
                    form.getOrDefault("supportInfo", "")
                );
                if (!result.success) {
                    sendJson(exchange, 400, errorJson(result.message));
                    return;
                }
                sendJson(exchange, 200, "{"
                    + "\"success\":true,"
                    + JsonUtil.field("message", "Vote recorded successfully. " + result.candidateName + " now has updated count and percentage.")
                    + "}");
            }));

        server.createContext("/api/results", exchange ->
            withMethod(exchange, "GET", () -> sendJson(exchange, 200, resultsJson())));

        server.createContext("/api/vote-records", exchange ->
            withMethod(exchange, "GET", () -> sendJson(exchange, 200, voteRecordsJson())));

        server.createContext("/api/audit", exchange ->
            withMethod(exchange, "GET", () -> sendJson(exchange, 200, auditJson())));

        server.createContext("/api/reset", exchange ->
            withMethod(exchange, "POST", () -> {
                dataStore.reset();
                sendJson(exchange, 200, successJson("Demo data reset successfully."));
            }));
    }

    private void withMethod(HttpExchange exchange, String method, ThrowingRunnable runnable) throws IOException {
        if (!method.equalsIgnoreCase(exchange.getRequestMethod())) {
            methodNotAllowed(exchange);
            return;
        }

        try {
            runnable.run();
        } catch (IllegalArgumentException exception) {
            sendJson(exchange, 400, errorJson(exception.getMessage()));
        } catch (Exception exception) {
            sendJson(exchange, 500, errorJson("Server error: " + exception.getMessage()));
        }
    }

    private String summaryJson() {
        AppState state = dataStore.getState();
        int totalVotes = dataStore.getTotalVotes();
        String leaderName = dataStore.getLeadingCandidate()
            .filter(candidate -> totalVotes > 0)
            .map(candidate -> candidate.name)
            .orElse("No votes yet");
        return "{"
            + JsonUtil.field("registeredVoters", state.voters.size()) + ","
            + JsonUtil.field("candidateCount", state.candidates.size()) + ","
            + JsonUtil.field("votesCast", totalVotes) + ","
            + JsonUtil.field("electionStatus", "Polling Open") + ","
            + JsonUtil.field("leader", leaderName)
            + "}";
    }

    private String votersJson() {
        StringBuilder output = new StringBuilder("[");
        List<AppState.Voter> voters = dataStore.getState().voters;
        for (int index = 0; index < voters.size(); index++) {
            AppState.Voter voter = voters.get(index);
            if (index > 0) {
                output.append(",");
            }
            output.append("{")
                .append(JsonUtil.field("name", voter.name)).append(",")
                .append(JsonUtil.field("voterId", voter.voterId)).append(",")
                .append(JsonUtil.field("identityNumber", voter.identityNumber)).append(",")
                .append(JsonUtil.field("booth", voter.booth)).append(",")
                .append(JsonUtil.field("fingerprint", voter.fingerprint)).append(",")
                .append(JsonUtil.field("support", voter.support)).append(",")
                .append(JsonUtil.field("notes", voter.notes)).append(",")
                .append(JsonUtil.field("hasVoted", voter.hasVoted))
                .append("}");
        }
        output.append("]");
        return output.toString();
    }

    private String candidatesJson() {
        StringBuilder output = new StringBuilder("[");
        List<AppState.Candidate> candidates = dataStore.getState().candidates;
        for (int index = 0; index < candidates.size(); index++) {
            AppState.Candidate candidate = candidates.get(index);
            if (index > 0) {
                output.append(",");
            }
            output.append("{")
                .append(JsonUtil.field("name", candidate.name)).append(",")
                .append(JsonUtil.field("candidateId", candidate.candidateId)).append(",")
                .append(JsonUtil.field("party", candidate.party)).append(",")
                .append(JsonUtil.field("symbol", candidate.symbol)).append(",")
                .append(JsonUtil.field("agenda", candidate.agenda)).append(",")
                .append(JsonUtil.field("votes", candidate.votes))
                .append("}");
        }
        output.append("]");
        return output.toString();
    }

    private String resultsJson() {
        StringBuilder output = new StringBuilder("{");
        int totalVotes = dataStore.getTotalVotes();
        output.append(JsonUtil.field("totalVotes", totalVotes)).append(",");
        output.append("\"results\":[");

        List<AppState.Candidate> candidates = dataStore.getState().candidates;
        for (int index = 0; index < candidates.size(); index++) {
            AppState.Candidate candidate = candidates.get(index);
            if (index > 0) {
                output.append(",");
            }
            double percentage = totalVotes == 0 ? 0.0 : (candidate.votes * 100.0) / totalVotes;
            output.append("{")
                .append(JsonUtil.field("name", candidate.name)).append(",")
                .append(JsonUtil.field("candidateId", candidate.candidateId)).append(",")
                .append(JsonUtil.field("party", candidate.party)).append(",")
                .append(JsonUtil.field("votes", candidate.votes)).append(",")
                .append("\"percentage\":\"").append(String.format("%.1f", percentage)).append("\"")
                .append("}");
        }

        output.append("],")
            .append(JsonUtil.field("leader", dataStore.getLeadingCandidate().map(candidate -> candidate.name).orElse("No votes yet")))
            .append("}");
        return output.toString();
    }

    private String voteRecordsJson() {
        StringBuilder output = new StringBuilder("[");
        List<AppState.VoteRecord> records = dataStore.getState().voteRecords;
        for (int index = 0; index < records.size(); index++) {
            AppState.VoteRecord record = records.get(index);
            if (index > 0) {
                output.append(",");
            }
            output.append("{")
                .append(JsonUtil.field("timestamp", record.timestamp)).append(",")
                .append(JsonUtil.field("voterId", record.voterId)).append(",")
                .append(JsonUtil.field("candidateId", record.candidateId)).append(",")
                .append(JsonUtil.field("candidateName", record.candidateName)).append(",")
                .append(JsonUtil.field("mode", record.mode)).append(",")
                .append(JsonUtil.field("verification", record.verification)).append(",")
                .append(JsonUtil.field("additionalInfo", record.additionalInfo))
                .append("}");
        }
        output.append("]");
        return output.toString();
    }

    private String auditJson() {
        StringBuilder output = new StringBuilder("[");
        List<String> auditLog = dataStore.getState().auditLog;
        for (int index = 0; index < auditLog.size(); index++) {
            if (index > 0) {
                output.append(",");
            }
            output.append("\"").append(JsonUtil.escape(auditLog.get(index))).append("\"");
        }
        output.append("]");
        return output.toString();
    }

    private String successJson(String message) {
        return "{"
            + "\"success\":true,"
            + JsonUtil.field("message", message)
            + "}";
    }

    private String errorJson(String message) {
        return "{"
            + "\"success\":false,"
            + JsonUtil.field("message", message)
            + "}";
    }

    private String required(Map<String, String> form, String key) {
        String value = form.getOrDefault(key, "").trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Missing field: " + key);
        }
        return value;
    }

    private String requiredUpper(Map<String, String> form, String key) {
        return required(form, key).toUpperCase();
    }

    private void methodNotAllowed(HttpExchange exchange) throws IOException {
        sendJson(exchange, 405, errorJson("Method not allowed."));
    }

    private void sendJson(HttpExchange exchange, int statusCode, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(statusCode, body.length);
        try (OutputStream outputStream = exchange.getResponseBody()) {
            outputStream.write(body);
        }
    }

    private void sendText(HttpExchange exchange, int statusCode, String text) throws IOException {
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", "text/plain; charset=utf-8");
        exchange.sendResponseHeaders(statusCode, body.length);
        try (OutputStream outputStream = exchange.getResponseBody()) {
            outputStream.write(body);
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static class StaticHandler implements HttpHandler {
        private final Path publicDirectory;

        private StaticHandler(Path publicDirectory) {
            this.publicDirectory = publicDirectory;
        }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            URI requestUri = exchange.getRequestURI();
            String requestPath = requestUri.getPath().equals("/") ? "/index.html" : requestUri.getPath();
            Path filePath = publicDirectory.resolve("." + requestPath).normalize();

            if (!filePath.startsWith(publicDirectory) || Files.isDirectory(filePath) || !Files.exists(filePath)) {
                sendNotFound(exchange);
                return;
            }

            byte[] body = Files.readAllBytes(filePath);
            exchange.getResponseHeaders().set("Content-Type", contentType(filePath));
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream outputStream = exchange.getResponseBody()) {
                outputStream.write(body);
            }
        }

        private void sendNotFound(HttpExchange exchange) throws IOException {
            byte[] body = "Not found".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(404, body.length);
            try (OutputStream outputStream = exchange.getResponseBody()) {
                outputStream.write(body);
            }
        }

        private String contentType(Path filePath) {
            String name = filePath.getFileName().toString().toLowerCase();
            if (name.endsWith(".html")) {
                return "text/html; charset=utf-8";
            }
            if (name.endsWith(".css")) {
                return "text/css; charset=utf-8";
            }
            if (name.endsWith(".js")) {
                return "application/javascript; charset=utf-8";
            }
            return "application/octet-stream";
        }
    }
}
