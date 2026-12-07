// Update this to your deployed Docker backend host/IP
const BACKEND_HOST = "localhost:8081";
const WS_URL = `ws://${BACKEND_HOST}/ws/telemetry`;
const REST_URL = `http://${BACKEND_HOST}/api/telemetry`;

const MAX_POINTS = 30;
const TEMP_THRESHOLD = 90.0;
const FUEL_THRESHOLD = 15.0;

const statusBadge = document.getElementById("statusBadge");
const tempCard = document.getElementById("tempCard");
const fuelCard = document.getElementById("fuelCard");
const tempValue = document.getElementById("tempValue");
const fuelValue = document.getElementById("fuelValue");
const currentValue = document.getElementById("currentValue");
const gpsValue = document.getElementById("gpsValue");
const mapsLink = document.getElementById("mapsLink");
const systemLog = document.getElementById("systemLog");

let sampleIndex = 0;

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
        pointRadius: 0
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

function updateDashboard(data) {
  // Temperature
  tempValue.textContent = `${data.temp.toFixed(1)} °C`;
  if (data.temp > TEMP_THRESHOLD) {
    tempCard.classList.add("alert-red");
    appendLog(`WARNING: High Engine Temp (${data.temp.toFixed(1)} °C > ${TEMP_THRESHOLD} °C)!`);
  } else {
    tempCard.classList.remove("alert-red");
  }

  // Fuel (Normal / Low only, blink red when low)
  const isLowFuel = typeof data.fuel === "boolean" ? data.fuel : Number(data.fuel) < FUEL_THRESHOLD;
  if (isLowFuel) {
    fuelValue.textContent = "LOW";
    fuelValue.style.color = "#ff4d4d";
    fuelCard.classList.add("blink-red");
    appendLog(`WARNING: Low Fuel Level!`);
  } else {
    fuelValue.textContent = "NORMAL";
    fuelValue.style.color = "#4fc3f7";
    fuelCard.classList.remove("blink-red");
  }

  // Current
  currentValue.textContent = `${data.current.toFixed(2)} A`;

  // GPS
  gpsValue.textContent = `${data.lat.toFixed(4)}, ${data.lng.toFixed(4)}`;
  mapsLink.href = `https://www.google.com/maps?q=${data.lat},${data.lng}`;

  // Chart (rolling 30 points)
  sampleIndex++;
  telemetryChart.data.labels.push(sampleIndex);
  telemetryChart.data.datasets[0].data.push(data.temp);

  if (telemetryChart.data.labels.length > MAX_POINTS) {
    telemetryChart.data.labels.shift();
    telemetryChart.data.datasets[0].data.shift();
  }
  telemetryChart.update();
}

function connectWebSocket() {
  setStatus("Connecting...", "connecting");
  const ws = new WebSocket(WS_URL);

  ws.onopen = () => {
    setStatus("Connected", "connected");
    appendLog("Connected to BikeGuard WebSocket.");
  };

  ws.onmessage = (event) => {
    try {
      const data = JSON.parse(event.data);
      updateDashboard(data);
    } catch (err) {
      appendLog("Invalid JSON received from backend.");
    }
  };

  ws.onclose = () => {
    setStatus("Disconnected", "disconnected");
    appendLog("WebSocket disconnected. Retrying in 3s...");
    setTimeout(connectWebSocket, 3000);
  };

  ws.onerror = () => {
    ws.close();
  };
}

document.getElementById("simulateBtn").addEventListener("click", () => {
  updateDashboard({
    temp: 70 + Math.random() * 30,
    fuel: 5 + Math.random() * 90,
    current: 0.5 + Math.random() * 4.5,
    vibration: 0.1 + Math.random() * 2.5,
    lat: 12.9716 + (Math.random() - 0.5) * 0.01,
    lng: 77.5946 + (Math.random() - 0.5) * 0.01
  });
});

document.getElementById("clearLogBtn").addEventListener("click", () => {
  systemLog.value = "";
});

// Initial REST fetch + WebSocket connection
fetch(REST_URL)
  .then((res) => res.json())
  .then((data) => {
    if (data && data.timestamp) updateDashboard(data);
  })
  .catch(() => {});

connectWebSocket();
