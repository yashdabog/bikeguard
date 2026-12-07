package com.bikeguard.controller;

import com.bikeguard.model.TelemetryData;
import com.bikeguard.service.TcpServerService;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class TelemetryController {

    private final TcpServerService tcpServerService;

    public TelemetryController(TcpServerService tcpServerService) {
        this.tcpServerService = tcpServerService;
    }

    @GetMapping("/telemetry")
    public TelemetryData getLatestTelemetry() {
        return tcpServerService.getLatestTelemetry();
    }
}
