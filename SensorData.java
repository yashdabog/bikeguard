import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Data model representing a single telemetry packet received from the ESP32.
 * Expected JSON format:
 * {"temp": 85.5, "fuel": 45.2, "current": 1.2, "lat": 12.9716, "lng": 77.5946, "vibration": 0.5}
 */
public class SensorData {

    private double temp;
    private double fuel;
    private double current;
    private double lat;
    private double lng;
    private double vibration;

    public SensorData() {
    }

    public SensorData(double temp, double fuel, double current, double lat, double lng, double vibration) {
        this.temp = temp;
        this.fuel = fuel;
        this.current = current;
        this.lat = lat;
        this.lng = lng;
        this.vibration = vibration;
    }

    /**
     * Lightweight JSON parser that extracts numeric fields from the ESP32 JSON payload
     * without requiring external libraries like Gson or Jackson.
     *
     * @param json Raw JSON string from ESP32
     * @return Populated SensorData instance
     * @throws IllegalArgumentException if the JSON is null, empty, or missing required fields
     */
    public static SensorData fromJson(String json) {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("Empty JSON payload");
        }

        double temp = extractDouble(json, "temp");
        double fuel = extractDouble(json, "fuel");
        double current = extractDouble(json, "current");
        double lat = extractDouble(json, "lat");
        double lng = extractDouble(json, "lng");
        double vibration = extractDouble(json, "vibration");

        return new SensorData(temp, fuel, current, lat, lng, vibration);
    }

    private static double extractDouble(String json, String key) {
        Pattern pattern = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)");
        Matcher matcher = pattern.matcher(json);
        if (matcher.find()) {
            return Double.parseDouble(matcher.group(1));
        }
        throw new IllegalArgumentException("Missing or invalid field: " + key);
    }

    public double getTemp() {
        return temp;
    }

    public void setTemp(double temp) {
        this.temp = temp;
    }

    public double getFuel() {
        return fuel;
    }

    public void setFuel(double fuel) {
        this.fuel = fuel;
    }

    public double getCurrent() {
        return current;
    }

    public void setCurrent(double current) {
        this.current = current;
    }

    public double getLat() {
        return lat;
    }

    public void setLat(double lat) {
        this.lat = lat;
    }

    public double getLng() {
        return lng;
    }

    public void setLng(double lng) {
        this.lng = lng;
    }

    public double getVibration() {
        return vibration;
    }

    public void setVibration(double vibration) {
        this.vibration = vibration;
    }

    @Override
    public String toString() {
        return String.format(
            "{\"temp\": %.1f, \"fuel\": %.1f, \"current\": %.2f, \"lat\": %.4f, \"lng\": %.4f, \"vibration\": %.2f}",
            temp, fuel, current, lat, lng, vibration
        );
    }
}
