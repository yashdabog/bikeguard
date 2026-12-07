const POLL_INTERVAL_MS = 2000;
const TEMP_THRESHOLD = 90.0;
const STORAGE_KEY = "bikeguard_api_url";

const statusBadge = document.getElementById("statusBadge");
const lastUpdateText = document.getElementById("lastUpdateText");
const apiUrlInput = document.getElementById("apiUrlInput");
const saveApiBtn = document.getElementById("saveApiBtn");
const tempCard = document.getElementById("tempCard");
const fuelCard = document.getElementById("fuelCard");
const tempValue = document.getElementById("tempValue");
const fuelValue = document.getElementById("fuelValue");
const currentValue = document.getElementById("currentValue");
const gpsValue = document.getElementById("gpsValue");
const gpsStatusText = document.getElementById("gpsStatusText");
const mapsLink = document.getElementById("mapsLink");
const systemLog = document.getElementById("systemLog");

let isConnected = null;
let lastLoggedReadingId = null;

function resolveApiBaseUrl() {
  const params = new URLSearchParams(window.location.search);
  const fromQuery = params.get("api");
  if (fromQuery) {
    const cleaned = fromQuery.replace(/\/+$/, "");
    localStorage.setItem(STORAGE_KEY, cleaned);
    return cleaned;
  }
  const saved = localStorage.getItem(STORAGE_KEY);
  if (saved) return saved.replace(/\/+$/, "");
  return "http://localhost:8080";
}

let apiBaseUrl = resolveApiBaseUrl();
apiUrlInput.value = apiBaseUrl;

// Initialize Chart.js
const ctx = document.getElementById("telemetryChart").getContext("2d");
const telemetryChart = new Chart(ctx, {
  type: "line",
  data: {
    labels: [],
    datasets: [
      {
        label: "Engine Temp (°C)",
        data: [],
        borderColor: "#ff7043",
        backgroundColor: "rgba(255, 112, 67, 0.15)",
        tension: 0.3,
        pointRadius: 2
      }
    ]
  },
  options: {
    responsive: true,
    maintainAspectRatio: false,
    animation: false,
    scales: {
      x: { ticks: { color: "#a0a0b8" }, grid: { color: "#3a3a52" } },
      y: { ticks: { color: "#a0a0b8" }, grid: { color: "#3a3a52" } }
    },
    plugins: {
      legend: { labels: { color: "#ffffff" } }
    }
  }
});

function appendLog(msg) {
  const time = new Date().toLocaleTimeString();
  systemLog.value += `[${time}] ${msg}\n`;
  systemLog.scrollTop = systemLog.scrollHeight;
}

function setStatus(text, stateClass) {
  statusBadge.textContent = text;
  statusBadge.className = `status ${stateClass}`;
}

function formatTimestamp(isoString) {
  if (!isoString) return "--";
  const d = new Date(isoString);
  return isNaN(d.getTime()) ? isoString : d.toLocaleString();
}

function updateTelemetryUI(data) {
  if (!data || data.empty) {
    lastUpdateText.textContent = "Last update: Waiting for ESP32 data...";
    return;
  }

  // Temperature
  const temp = Number(data.temperature ?? 0);
  tempValue.textContent = `${temp.toFixed(1)} °C`;
  if (temp > TEMP_THRESHOLD) {
    tempCard.classList.add("alert-red");
    if (data.id !== lastLoggedReadingId) {
      appendLog(`WARNING: High Engine Temp (${temp.toFixed(1)} °C > ${TEMP_THRESHOLD} °C)!`);
    }
  } else {
    tempCard.classList.remove("alert-red");
  }

  // Fuel (NORMAL / LOW only, blink red when LOW)
  const fuelStatus = String(data.fuel_status || "NORMAL").toUpperCase();
  const isLowFuel = fuelStatus === "LOW";
  fuelValue.textContent = isLowFuel ? "LOW" : "NORMAL";
  fuelValue.style.color = isLowFuel ? "#ff4d4d" : "#4fc3f7";
  if (isLowFuel) {
    fuelCard.classList.add("blink-red");
    if (data.id !== lastLoggedReadingId) {
      appendLog("WARNING: Low Fuel Level!");
    }
  } else {
    fuelCard.classList.remove("blink-red");
  }

  // Current Draw (optional if not in DB schema)
  currentValue.textContent = data.current !== undefined ? `${Number(data.current).toFixed(2)} A` : "N/A";

  // GPS & Status
  const lat = Number(data.latitude ?? 0);
  const lng = Number(data.longitude ?? 0);
  const gpsStatus = data.gps_status || "UNKNOWN";
  gpsValue.textContent = `${lat.toFixed(4)}, ${lng.toFixed(4)}`;
  gpsStatusText.textContent = `Status: ${gpsStatus}`;
  mapsLink.href = `https://www.google.com/maps?q=${lat},${lng}`;

  // Last Update Time
  lastUpdateText.textContent = `Last update: ${formatTimestamp(data.created_at)}`;
  lastLoggedReadingId = data.id;
}

function updateChartHistory(historyRows) {
  if (!Array.isArray(historyRows)) return;
  telemetryChart.data.labels = historyRows.map((row) => {
    if (!row.created_at) return `#${row.id}`;
    const d = new Date(row.created_at);
    return isNaN(d.getTime()) ? `#${row.id}` : d.toLocaleTimeString();
  });
  telemetryChart.data.datasets[0].data = historyRows.map((row) => Number(row.temperature ?? 0));
  telemetryChart.update();
}

async function pollBackend() {
  try {
    const [statusRes, latestRes, historyRes] = await Promise.all([
      fetch(`${apiBaseUrl}/api/status`),
      fetch(`${apiBaseUrl}/api/latest`),
      fetch(`${apiBaseUrl}/api/history?limit=30`)
    ]);

    if (!statusRes.ok || !latestRes.ok || !historyRes.ok) {
      throw new Error(`HTTP ${statusRes.status}/${latestRes.status}/${historyRes.status}`);
    }

    const statusData = await statusRes.json();
    const latestData = await latestRes.json();
    const historyData = await historyRes.json();

    if (statusData.database === "connected") {
      setStatus("Connected", "connected");
      if (isConnected !== true) {
        appendLog(`Connected to BikeGuard API (${apiBaseUrl}).`);
        isConnected = true;
      }
    } else {
      setStatus("DB Offline", "connecting");
      if (isConnected !== false) {
        appendLog("Backend reachable, but MySQL database is disconnected.");
        isConnected = false;
      }
    }

    updateTelemetryUI(latestData);
    updateChartHistory(historyData);
  } catch (err) {
    setStatus("Disconnected", "disconnected");
    if (isConnected !== false) {
      appendLog(`Cannot reach backend at ${apiBaseUrl}. Retrying every 2s...`);
      isConnected = false;
    }
  }
}

saveApiBtn.addEventListener("click", () => {
  const newUrl = apiUrlInput.value.trim().replace(/\/+$/, "");
  if (!newUrl) return;
  apiBaseUrl = newUrl;
  localStorage.setItem(STORAGE_KEY, apiBaseUrl);
  isConnected = null;
  setStatus("Connecting...", "connecting");
  appendLog(`Switched backend API URL to ${apiBaseUrl}`);
  pollBackend();
});

document.getElementById("clearLogBtn").addEventListener("click", () => {
  systemLog.value = "";
});

// Start polling immediately and every 2 seconds
setStatus("Connecting...", "connecting");
pollBackend();
setInterval(pollBackend, POLL_INTERVAL_MS);
