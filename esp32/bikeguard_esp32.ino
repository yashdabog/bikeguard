#include <WiFi.h>

// Wi-Fi Credentials
const char* ssid = "YOUR_WIFI_SSID";
const char* password = "YOUR_WIFI_PASSWORD";

// Deployed Java Backend IP/Host & TCP Port
const char* serverHost = "YOUR_BACKEND_IP";
const uint16_t serverPort = 8080;

WiFiClient client;
unsigned long lastSendTime = 0;
const unsigned long sendIntervalMs = 2000;

void setup() {
  Serial.begin(115200);
  WiFi.begin(ssid, password);

  Serial.print("Connecting to Wi-Fi");
  while (WiFi.status() != WL_CONNECTED) {
    delay(500);
    Serial.print(".");
  }
  Serial.println("\nWi-Fi connected! IP: " + WiFi.localIP().toString());
}

void loop() {
  if (!client.connected()) {
    Serial.println("Connecting to BikeGuard Backend...");
    if (!client.connect(serverHost, serverPort)) {
      Serial.println("Connection failed. Retrying in 2s...");
      delay(2000);
      return;
    }
    Serial.println("Connected to BikeGuard Backend!");
  }

  if (millis() - lastSendTime >= sendIntervalMs) {
    lastSendTime = millis();

    // Replace with real sensor readings (DS18B20, Fuel, ACS712, MPU6050, NEO-6M)
    float temp = 85.5;
    float fuel = 45.2;
    float current = 1.2;
    float vibration = 0.5;
    float lat = 12.9716;
    float lng = 77.5946;

    String payload = String("{\"temp\": ") + String(temp, 1) +
                     ", \"fuel\": " + String(fuel, 1) +
                     ", \"current\": " + String(current, 2) +
                     ", \"vibration\": " + String(vibration, 2) +
                     ", \"lat\": " + String(lat, 4) +
                     ", \"lng\": " + String(lng, 4) + "}";

    client.println(payload); // Sends JSON ending with '\n'
    Serial.println("Sent: " + payload);
  }
}
