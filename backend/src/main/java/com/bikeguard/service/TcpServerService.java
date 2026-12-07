package com.bikeguard.service;

import com.bikeguard.model.TelemetryData;
import com.bikeguard.websocket.TelemetryWebSocketHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class TcpServerService {

    private static final int TCP_PORT = 8080;

    private final TelemetryWebSocketHandler webSocketHandler;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AtomicReference<TelemetryData> latestTelemetry = new AtomicReference<>(new TelemetryData());

    private volatile boolean running = true;
    private ServerSocket serverSocket;

    public TcpServerService(TelemetryWebSocketHandler webSocketHandler) {
        this.webSocketHandler = webSocketHandler;
    }

    @PostConstruct
    public void startTcpServer() {
        Thread thread = new Thread(() -> {
            try {
                serverSocket = new ServerSocket(TCP_PORT);
                System.out.println("[BikeGuard] TCP Server listening for ESP32 on port " + TCP_PORT);

                while (running && !serverSocket.isClosed()) {
                    try (Socket client = serverSocket.accept();
                         BufferedReader reader = new BufferedReader(new InputStreamReader(client.getInputStream()))) {

                        System.out.println("[BikeGuard] ESP32 connected: " + client.getInetAddress().getHostAddress());
                        String line;
                        while (running && (line = reader.readLine()) != null) {
                            handlePayload(line);
                        }
                    } catch (IOException e) {
                        if (running) {
                            System.err.println("[BikeGuard] ESP32 connection error: " + e.getMessage());
                        }
                    }
                }
            } catch (IOException e) {
                if (running) {
                    System.err.println("[BikeGuard] Failed to start TCP server: " + e.getMessage());
                }
            }
        }, "ESP32-TCP-Listener");
        thread.setDaemon(true);
        thread.start();
    }

    private void handlePayload(String jsonLine) {
        try {
            TelemetryData data = objectMapper.readValue(jsonLine, TelemetryData.class);
            data.setTimestamp(System.currentTimeMillis());
            latestTelemetry.set(data);
            webSocketHandler.broadcast(objectMapper.writeValueAsString(data));
        } catch (Exception e) {
            System.err.println("[BikeGuard] Invalid JSON ignored: " + jsonLine);
        }
    }

    public TelemetryData getLatestTelemetry() {
        return latestTelemetry.get();
    }

    @PreDestroy
    public void stopTcpServer() {
        running = false;
        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (IOException ignored) {
        }
    }
}
