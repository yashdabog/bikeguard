package com.bikeguard.model;

public class TelemetryData {
    private double temp;
    private double fuel;
    private double current;
    private double vibration;
    private double lat;
    private double lng;
    private long timestamp;

    public TelemetryData() {
        this.timestamp = System.currentTimeMillis();
    }

    public double getTemp() { return temp; }
    public void setTemp(double temp) { this.temp = temp; }

    public double getFuel() { return fuel; }
    public void setFuel(double fuel) { this.fuel = fuel; }

    public double getCurrent() { return current; }
    public void setCurrent(double current) { this.current = current; }

    public double getVibration() { return vibration; }
    public void setVibration(double vibration) { this.vibration = vibration; }

    public double getLat() { return lat; }
    public void setLat(double lat) { this.lat = lat; }

    public double getLng() { return lng; }
    public void setLng(double lng) { this.lng = lng; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
}
