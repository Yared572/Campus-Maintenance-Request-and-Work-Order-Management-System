package com.dbu.maintenance.presentation;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.Base64;

final class ApiClient {
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    CompletableFuture<String> call(String base, String method, String path, String body,
            String username, String password, boolean authenticated) {
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + path))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(15));
            addAuth(request, username, password, authenticated);
            if (method.equals("GET")) {
                request.GET();
            } else {
                request.method(method, HttpRequest.BodyPublishers.ofString(body == null ? "{}" : body));
            }
            return client.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString())
                    .thenApply(ApiClient::statusAndBody)
                    .exceptionally(ApiClient::errorResponse);
        } catch (Exception exception) {
            return CompletableFuture.completedFuture("ERROR: " + exception.getMessage());
        }
    }

    CompletableFuture<HttpResponse<byte[]>> getPhoto(String base, String path, String username, String password) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + path))
                .GET()
                .timeout(Duration.ofSeconds(15));
        addAuth(request, username, password, true);
        return client.sendAsync(request.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    CompletableFuture<String> uploadPhotos(String base, long requestId, List<File> files,
            String username, String password) {
        String boundary = "----CampusCare" + UUID.randomUUID();
        try {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            for (File file : files) {
                String safeName = file.getName().replace("\"", "_").replace("\r", "_").replace("\n", "_");
                body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"files\"; filename=\""
                        + safeName + "\"\r\nContent-Type: " + imageType(file) + "\r\n\r\n")
                        .getBytes(StandardCharsets.UTF_8));
                body.write(Files.readAllBytes(file.toPath()));
                body.write("\r\n".getBytes(StandardCharsets.UTF_8));
            }
            body.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

            HttpRequest.Builder request = HttpRequest.newBuilder(
                    URI.create(base + "/api/requests/" + requestId + "/photos"))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .timeout(Duration.ofSeconds(30))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
            addAuth(request, username, password, true);
            return client.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString())
                    .thenApply(ApiClient::statusAndBody)
                    .exceptionally(ApiClient::errorResponse);
        } catch (IOException exception) {
            return CompletableFuture.completedFuture("ERROR: Could not read selected photos");
        }
    }

    private void addAuth(HttpRequest.Builder request, String username, String password, boolean authenticated) {
        if (authenticated && username != null && password != null) {
            String credentials = Base64.getEncoder()
                    .encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
            request.header("Authorization", "Basic " + credentials);
        }
    }

    private static String statusAndBody(HttpResponse<String> response) {
        return response.statusCode() + "\n" + response.body();
    }

    private static String errorResponse(Throwable error) {
        Throwable cause = error.getCause() == null ? error : error.getCause();
        return "ERROR: " + cause.getMessage();
    }

    private String imageType(File file) {
        String name = file.getName().toLowerCase(java.util.Locale.ROOT);
        if (name.endsWith(".png")) {
            return "image/png";
        }
        if (name.endsWith(".gif")) {
            return "image/gif";
        }
        return "image/jpeg";
    }
}
