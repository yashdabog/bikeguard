import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TextArea;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Random;

/**
 * BikeGuard AI - JavaFX Live Telemetry & Predictive Maintenance Dashboard.
 * Listens on TCP port 8080 for newline-delimited JSON packets from an ESP32.
 */
public class BikeGuardDashboard extends Application {

    private static final int SERVER_PORT = 8080;
    private static final int MAX_DATA_POINTS = 30;
    private static final double TEMP_ALERT_THRESHOLD = 90.0;
    private static final double FUEL_ALERT_THRESHOLD = 15.0;

    // Color Palette
    private static final String BG_DARK = "#1e1e2f";
    private static final String CARD_BG = "#2b2b3d";
    private static final String TEXT_PRIMARY = "#ffffff";
    private static final String TEXT_SECONDARY = "#a0a0b8";
    private static final String BORDER_NORMAL = "#3a3a52";
    private static final String BORDER_ALERT_RED = "#ff4d4d";
    private static final String BORDER_ALERT_ORANGE = "#ff9800";

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    // Networking state
    private volatile boolean running = true;
    private ServerSocket serverSocket;
    private Socket clientSocket;
    private Thread serverThread;

    // UI Components - Status & Controls
    private Label statusLabel;
    private TextArea logArea;

    // UI Components - Telemetry Cards
    private VBox tempCard;
    private Label tempValueLabel;

    private VBox fuelCard;
    private Label fuelValueLabel;
    private ProgressBar fuelProgressBar;

    private Label currentValueLabel;
    private Label vibrationValueLabel;

    private Label gpsCoordsLabel;
    private Hyperlink mapsLink;
    private double latestLat = 12.9716;
    private double latestLng = 77.5946;

    // Charting
    private XYChart.Series<Number, Number> tempSeries;
    private XYChart.Series<Number, Number> vibrationSeries;
    private int dataPointIndex = 0;

    private final Random random = new Random();

    @Override
    public void start(Stage primaryStage) {
        primaryStage.setTitle("BikeGuard AI - Smart Bike Telemetry Dashboard");

        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color: " + BG_DARK + ";");
        root.setPadding(new Insets(16));

        // Top Header
        root.setTop(createHeader());

        // Center Content: Telemetry Cards + LineChart
        VBox centerBox = new VBox(16);
        centerBox.setPadding(new Insets(16, 0, 16, 0));
        centerBox.getChildren().addAll(createTelemetryGrid(), createChartSection());
        VBox.setVgrow(centerBox.getChildren().get(1), Priority.ALWAYS);
        root.setCenter(centerBox);

        // Bottom: System Log
        root.setBottom(createLogSection());

        Scene scene = new Scene(root, 1050, 760);
        primaryStage.setScene(scene);

        // Gracefully close sockets when the window is closed
        primaryStage.setOnCloseRequest(event -> {
            shutdownServer();
            Platform.exit();
        });

        primaryStage.show();

        // Start TCP Server in background thread
        startServer();
    }

    private HBox createHeader() {
        HBox header = new HBox(12);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(0, 0, 12, 0));
        header.setStyle("-fx-border-color: " + BORDER_NORMAL + "; -fx-border-width: 0 0 1 0;");

        Label titleLabel = new Label("BikeGuard AI");
        titleLabel.setStyle("-fx-font-size: 24px; -fx-font-weight: bold; -fx-text-fill: " + TEXT_PRIMARY + ";");

        Label subtitleLabel = new Label("ESP32 Predictive Maintenance");
        subtitleLabel.setStyle("-fx-font-size: 13px; -fx-text-fill: " + TEXT_SECONDARY + ";");

        VBox titleBox = new VBox(2, titleLabel, subtitleLabel);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        statusLabel = new Label("Waiting for ESP32...");
        statusLabel.setStyle(getStatusStyle("#ff9800"));

        Button simulateBtn = createStyledButton("Simulate Data", "#3f51b5");
        simulateBtn.setOnAction(e -> simulateData());

        Button clearLogBtn = createStyledButton("Clear Log", "#546e7a");
        clearLogBtn.setOnAction(e -> logArea.clear());

        Button disconnectBtn = createStyledButton("Disconnect ESP32", "#d32f2f");
        disconnectBtn.setOnAction(e -> disconnectEsp32());

        header.getChildren().addAll(titleBox, spacer, statusLabel, simulateBtn, clearLogBtn, disconnectBtn);
        return header;
    }

    private GridPane createTelemetryGrid() {
        GridPane grid = new GridPane();
        grid.setHgap(14);
        grid.setVgap(14);

        for (int i = 0; i < 5; i++) {
            ColumnConstraints col = new ColumnConstraints();
            col.setPercentWidth(20);
            grid.getColumnConstraints().add(col);
        }

        // 1. Engine Temp Card
        tempValueLabel = new Label("-- °C");
        tempValueLabel.setStyle("-fx-font-size: 26px; -fx-font-weight: bold; -fx-text-fill: #ff7043;");
        tempCard = createCard("ENGINE TEMP", tempValueLabel);

        // 2. Fuel Level Card
        fuelValueLabel = new Label("-- %");
        fuelValueLabel.setStyle("-fx-font-size: 26px; -fx-font-weight: bold; -fx-text-fill: #4fc3f7;");
        fuelProgressBar = new ProgressBar(0);
        fuelProgressBar.setMaxWidth(Double.MAX_VALUE);
        fuelProgressBar.setPrefHeight(10);
        fuelProgressBar.setStyle("-fx-accent: #4fc3f7;");
        fuelCard = createCard("FUEL LEVEL", fuelValueLabel, fuelProgressBar);

        // 3. Current Draw Card
        currentValueLabel = new Label("-- A");
        currentValueLabel.setStyle("-fx-font-size: 26px; -fx-font-weight: bold; -fx-text-fill: #aed581;");
        VBox currentCard = createCard("CURRENT DRAW", currentValueLabel);

        // 4. Vibration Card (MPU6050)
        vibrationValueLabel = new Label("-- g");
        vibrationValueLabel.setStyle("-fx-font-size: 26px; -fx-font-weight: bold; -fx-text-fill: #ba68c8;");
        VBox vibrationCard = createCard("VIBRATION (MPU6050)", vibrationValueLabel);

        // 5. GPS Location Card
        gpsCoordsLabel = new Label("12.9716, 77.5946");
        gpsCoordsLabel.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: " + TEXT_PRIMARY + ";");
        mapsLink = new Hyperlink("Open in Google Maps");
        mapsLink.setStyle("-fx-text-fill: #64b5f6; -fx-font-size: 12px; -fx-padding: 0;");
        mapsLink.setOnAction(e -> {
            String url = String.format("https://www.google.com/maps?q=%.6f,%.6f", latestLat, latestLng);
            getHostServices().showDocument(url);
        });
        VBox gpsCard = createCard("GPS LOCATION", gpsCoordsLabel, mapsLink);

        grid.add(tempCard, 0, 0);
        grid.add(fuelCard, 1, 0);
        grid.add(currentCard, 2, 0);
        grid.add(vibrationCard, 3, 0);
        grid.add(gpsCard, 4, 0);

        return grid;
    }

    private VBox createCard(String title, javafx.scene.Node... content) {
        VBox card = new VBox(8);
        card.setPadding(new Insets(14));
        card.setAlignment(Pos.CENTER_LEFT);
        card.setStyle(getCardStyle(BORDER_NORMAL));

        Label titleLabel = new Label(title);
        titleLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: " + TEXT_SECONDARY + ";");

        card.getChildren().add(titleLabel);
        card.getChildren().addAll(content);
        return card;
    }

    private VBox createChartSection() {
        NumberAxis xAxis = new NumberAxis();
        xAxis.setLabel("Sample Index");
        xAxis.setForceZeroInRange(false);
        xAxis.setAutoRanging(true);
        xAxis.setTickLabelFill(javafx.scene.paint.Color.web(TEXT_SECONDARY));

        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel("Value");
        yAxis.setTickLabelFill(javafx.scene.paint.Color.web(TEXT_SECONDARY));

        LineChart<Number, Number> lineChart = new LineChart<>(xAxis, yAxis);
        lineChart.setTitle("Live Edge AI Telemetry (Last 30 Samples)");
        lineChart.setAnimated(false);
        lineChart.setCreateSymbols(false);
        lineChart.setStyle("-fx-background-color: " + CARD_BG + "; -fx-background-radius: 10; -fx-padding: 10;");

        tempSeries = new XYChart.Series<>();
        tempSeries.setName("Engine Temp (°C)");

        vibrationSeries = new XYChart.Series<>();
        vibrationSeries.setName("Vibration (g)");

        lineChart.getData().addAll(tempSeries, vibrationSeries);

        VBox chartBox = new VBox(lineChart);
        VBox.setVgrow(lineChart, Priority.ALWAYS);
        return chartBox;
    }

    private VBox createLogSection() {
        Label logTitle = new Label("SYSTEM LOG");
        logTitle.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-text-fill: " + TEXT_SECONDARY + ";");

        logArea = new TextArea();
        logArea.setEditable(false);
        logArea.setPrefRowCount(5);
        logArea.setWrapText(true);
        logArea.setStyle(
            "-fx-control-inner-background: " + CARD_BG + "; " +
            "-fx-text-fill: #e0e0e0; " +
            "-fx-font-family: 'Consolas', monospace; " +
            "-fx-font-size: 12px; " +
            "-fx-border-color: " + BORDER_NORMAL + "; " +
            "-fx-border-radius: 6;"
        );

        VBox logBox = new VBox(6, logTitle, logArea);
        return logBox;
    }

    // ==================== NETWORKING ====================

    private void startServer() {
        serverThread = new Thread(() -> {
            try {
                serverSocket = new ServerSocket(SERVER_PORT);
                updateStatus("Waiting for ESP32...", "#ff9800");
                appendLog("TCP Server listening on port " + SERVER_PORT + "...");

                while (running && !serverSocket.isClosed()) {
                    try {
                        clientSocket = serverSocket.accept();
                        updateStatus("Connected", "#4caf50");
                        appendLog("ESP32 connected from " + clientSocket.getInetAddress().getHostAddress());

                        BufferedReader reader = new BufferedReader(
                            new InputStreamReader(clientSocket.getInputStream())
                        );

                        String line;
                        while (running && (line = reader.readLine()) != null) {
                            processIncomingJson(line);
                        }

                        if (running) {
                            updateStatus("Disconnected", "#f44336");
                            appendLog("ESP32 disconnected.");
                        }
                    } catch (IOException e) {
                        if (running) {
                            updateStatus("Disconnected", "#f44336");
                            appendLog("Connection closed: " + e.getMessage());
                        }
                    }
                }
            } catch (IOException e) {
                if (running) {
                    updateStatus("Disconnected", "#f44336");
                    appendLog("Server error: " + e.getMessage());
                }
            }
        }, "ESP32-TCP-Server");

        serverThread.setDaemon(true);
        serverThread.start();
    }

    private void disconnectEsp32() {
        appendLog("Disconnecting ESP32 and closing server socket...");
        shutdownServer();
        updateStatus("Disconnected", "#f44336");
    }

    private void shutdownServer() {
        running = false;
        try {
            if (clientSocket != null && !clientSocket.isClosed()) {
                clientSocket.close();
            }
        } catch (IOException ignored) {
        }
        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (IOException ignored) {
        }
    }

    // ==================== DATA PROCESSING & UI UPDATES ====================

    private void processIncomingJson(String jsonLine) {
        try {
            SensorData data = SensorData.fromJson(jsonLine);
            Platform.runLater(() -> updateDashboard(data));
        } catch (Exception e) {
            appendLog("Malformed JSON ignored: " + jsonLine);
        }
    }

    private void updateDashboard(SensorData data) {
        // 1. Update Engine Temp & Check Alert
        tempValueLabel.setText(String.format("%.1f °C", data.getTemp()));
        if (data.getTemp() > TEMP_ALERT_THRESHOLD) {
            tempCard.setStyle(getCardStyle(BORDER_ALERT_RED));
            appendLog(String.format("WARNING: High Engine Temp (%.1f °C > %.1f °C)!", data.getTemp(), TEMP_ALERT_THRESHOLD));
        } else {
            tempCard.setStyle(getCardStyle(BORDER_NORMAL));
        }

        // 2. Update Fuel Level & Check Alert
        double fuelPct = Math.max(0, Math.min(100, data.getFuel()));
        fuelValueLabel.setText(String.format("%.1f %%", fuelPct));
        fuelProgressBar.setProgress(fuelPct / 100.0);
        if (fuelPct < FUEL_ALERT_THRESHOLD) {
            fuelCard.setStyle(getCardStyle(BORDER_ALERT_ORANGE));
            fuelProgressBar.setStyle("-fx-accent: " + BORDER_ALERT_ORANGE + ";");
            appendLog(String.format("WARNING: Low Fuel Level (%.1f %% < %.1f %%)!", fuelPct, FUEL_ALERT_THRESHOLD));
        } else {
            fuelCard.setStyle(getCardStyle(BORDER_NORMAL));
            fuelProgressBar.setStyle("-fx-accent: #4fc3f7;");
        }

        // 3. Update Current & Vibration
        currentValueLabel.setText(String.format("%.2f A", data.getCurrent()));
        vibrationValueLabel.setText(String.format("%.2f g", data.getVibration()));

        // 4. Update GPS
        latestLat = data.getLat();
        latestLng = data.getLng();
        gpsCoordsLabel.setText(String.format("%.4f, %.4f", latestLat, latestLng));

        // 5. Update Rolling LineChart (Last 30 points)
        dataPointIndex++;
        tempSeries.getData().add(new XYChart.Data<>(dataPointIndex, data.getTemp()));
        vibrationSeries.getData().add(new XYChart.Data<>(dataPointIndex, data.getVibration()));

        if (tempSeries.getData().size() > MAX_DATA_POINTS) {
            tempSeries.getData().remove(0);
        }
        if (vibrationSeries.getData().size() > MAX_DATA_POINTS) {
            vibrationSeries.getData().remove(0);
        }
    }

    private void simulateData() {
        double simTemp = 70.0 + random.nextDouble() * 30.0;       // 70 - 100 °C
        double simFuel = 5.0 + random.nextDouble() * 90.0;        // 5 - 95 %
        double simCurrent = 0.5 + random.nextDouble() * 4.5;      // 0.5 - 5.0 A
        double simVibration = 0.1 + random.nextDouble() * 2.5;    // 0.1 - 2.6 g
        double simLat = 12.9716 + (random.nextDouble() - 0.5) * 0.01;
        double simLng = 77.5946 + (random.nextDouble() - 0.5) * 0.01;

        String simulatedJson = String.format(
            "{\"temp\": %.1f, \"fuel\": %.1f, \"current\": %.2f, \"lat\": %.4f, \"lng\": %.4f, \"vibration\": %.2f}",
            simTemp, simFuel, simCurrent, simLat, simLng, simVibration
        );

        processIncomingJson(simulatedJson);
    }

    private void updateStatus(String text, String colorHex) {
        Platform.runLater(() -> {
            statusLabel.setText(text);
            statusLabel.setStyle(getStatusStyle(colorHex));
        });
    }

    private void appendLog(String message) {
        String timestamp = LocalTime.now().format(TIME_FMT);
        Platform.runLater(() -> {
            logArea.appendText("[" + timestamp + "] " + message + "\n");
        });
    }

    // ==================== STYLING HELPERS ====================

    private String getCardStyle(String borderColor) {
        return "-fx-background-color: " + CARD_BG + "; " +
               "-fx-background-radius: 10; " +
               "-fx-border-color: " + borderColor + "; " +
               "-fx-border-width: 2; " +
               "-fx-border-radius: 10;";
    }

    private String getStatusStyle(String colorHex) {
        return "-fx-background-color: " + CARD_BG + "; " +
               "-fx-text-fill: " + colorHex + "; " +
               "-fx-font-weight: bold; " +
               "-fx-padding: 6 12 6 12; " +
               "-fx-background-radius: 14; " +
               "-fx-border-color: " + colorHex + "; " +
               "-fx-border-radius: 14;";
    }

    private Button createStyledButton(String text, String bgColor) {
        Button btn = new Button(text);
        btn.setStyle(
            "-fx-background-color: " + bgColor + "; " +
            "-fx-text-fill: white; " +
            "-fx-font-weight: bold; " +
            "-fx-padding: 7 14 7 14; " +
            "-fx-background-radius: 6; " +
            "-fx-cursor: hand;"
        );
        return btn;
    }

    public static void main(String[] args) {
        launch(args);
    }
}
