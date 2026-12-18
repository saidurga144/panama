const PRESETS = {
    atm: { name: "ATM Baseline", spot: 100, strike: 100, yearsToMaturity: 1.0, riskFreeRate: 0.05, volatility: 0.20 },
    itm: { name: "ITM Call", spot: 120, strike: 100, yearsToMaturity: 0.75, riskFreeRate: 0.045, volatility: 0.22 },
    otm: { name: "OTM Put", spot: 85, strike: 100, yearsToMaturity: 0.5, riskFreeRate: 0.04, volatility: 0.28 },
    highvol: { name: "High Volatility", spot: 100, strike: 105, yearsToMaturity: 1.5, riskFreeRate: 0.05, volatility: 0.65 }
};

const RANGE_PAIRS = [
    ["spotRange", "spot"],
    ["strikeRange", "strike"],
    ["yearsRange", "yearsToMaturity"],
    ["rateRange", "riskFreeRate"],
    ["volRange", "volatility"]
];

const scenarios = [
    { ...PRESETS.atm },
    { ...PRESETS.itm },
    { ...PRESETS.otm },
    { ...PRESETS.highvol }
];

const appRoot = document.getElementById("appRoot");
const mainNav = document.getElementById("mainNav");
const form = document.getElementById("pricingForm");
const errorBanner = document.getElementById("errorBanner");
const navHealthPill = document.getElementById("navHealthPill");
const navHealthText = document.getElementById("navHealthText");
const healthJson = document.getElementById("healthJson");
const priceJson = document.getElementById("priceJson");
const bentoHealthStatus = document.getElementById("bentoHealthStatus");
const bentoHealthSummary = document.getElementById("bentoHealthSummary");
const savedCountBadge = document.getElementById("savedCountBadge");
const scenarioList = document.getElementById("scenarioList");
const scenarioSearch = document.getElementById("scenarioSearch");

function fmt(num, digits = 6) {
    return Number.isFinite(num) ? num.toFixed(digits) : "—";
}

function updateCompactNav() {
    mainNav.dataset.compact = window.scrollY > 80 ? "true" : "false";
}

async function checkHealth() {
    const start = performance.now();
    try {
        const res = await fetch("/api/health", { cache: "no-store" });
        const data = await res.json();
        const ms = Math.round(performance.now() - start);
        if (res.ok && data.status === "UP") {
            navHealthPill.className = "fpt-health-pill is-up";
            navHealthText.textContent = `UP · ${ms} ms`;
            bentoHealthStatus.textContent = "UP";
            bentoHealthSummary.textContent = `Service ${data.service} is healthy on Java ${data.javaVersion} (${ms} ms round-trip).`;
        } else {
            navHealthPill.className = "fpt-health-pill is-down";
            navHealthText.textContent = "DEGRADED";
            bentoHealthStatus.textContent = "DEGRADED";
        }
        healthJson.textContent = JSON.stringify(data, null, 2);
    } catch (err) {
        navHealthPill.className = "fpt-health-pill is-down";
        navHealthText.textContent = "DOWN";
        bentoHealthStatus.textContent = "DOWN";
        bentoHealthSummary.textContent = `Unable to reach /api/health: ${err.message}`;
        healthJson.textContent = JSON.stringify({ status: "DOWN", error: err.message }, null, 2);
    }
}

function readInputs() {
    return {
        spot: parseFloat(document.getElementById("spot").value),
        strike: parseFloat(document.getElementById("strike").value),
        yearsToMaturity: parseFloat(document.getElementById("yearsToMaturity").value),
        riskFreeRate: parseFloat(document.getElementById("riskFreeRate").value),
        volatility: parseFloat(document.getElementById("volatility").value)
    };
}

function applyInputs(values) {
    for (const [rangeId, inputId] of RANGE_PAIRS) {
        document.getElementById(inputId).value = values[inputId];
        document.getElementById(rangeId).value = values[inputId];
    }
    calculatePrice();
}

function showError(message) {
    errorBanner.textContent = message;
    errorBanner.classList.remove("hidden");
}

function clearError() {
    errorBanner.textContent = "";
    errorBanner.classList.add("hidden");
}

async function calculatePrice() {
    clearError();
    const inputs = readInputs();
    const start = performance.now();

    try {
        const res = await fetch("/api/price", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(inputs)
        });
        const data = await res.json();
        const elapsed = (performance.now() - start).toFixed(1);

        if (!res.ok) {
            showError(data.error || "Invalid pricing inputs");
            return;
        }

        const r = data.result;
        document.getElementById("callPrice").textContent = `₹${fmt(r.callPrice, 4)}`;
        document.getElementById("putPrice").textContent = `₹${fmt(r.putPrice, 4)}`;
        document.getElementById("callMeta").textContent = `Delta: ${fmt(r.callDelta, 4)} · Theta: ${fmt(r.callTheta, 4)}`;
        document.getElementById("putMeta").textContent = `Delta: ${fmt(r.putDelta, 4)} · Theta: ${fmt(r.putTheta, 4)}`;

        document.getElementById("heroSpotStrike").textContent = `S=${inputs.spot} · K=${inputs.strike}`;
        document.getElementById("heroCallPrice").textContent = `₹${fmt(r.callPrice, 2)}`;
        document.getElementById("heroPutPrice").textContent = `₹${fmt(r.putPrice, 2)}`;
        document.getElementById("heroDeltaBar").style.width = `${Math.min(100, Math.max(8, Math.abs(r.callDelta) * 100))}%`;
        document.getElementById("heroGammaBar").style.width = `${Math.min(100, Math.max(8, r.gamma * 2400))}%`;
        document.getElementById("heroVegaBar").style.width = `${Math.min(100, Math.max(8, r.vega * 1.8))}%`;

        document.getElementById("callDelta").textContent = fmt(r.callDelta);
        document.getElementById("putDelta").textContent = fmt(r.putDelta);
        document.getElementById("gamma").textContent = fmt(r.gamma);
        document.getElementById("vega").textContent = fmt(r.vega);
        document.getElementById("callTheta").textContent = fmt(r.callTheta);
        document.getElementById("putTheta").textContent = fmt(r.putTheta);
        document.getElementById("callRho").textContent = fmt(r.callRho);
        document.getElementById("putRho").textContent = fmt(r.putRho);
        document.getElementById("latencyBadge").textContent = `POST /api/price · ${elapsed} ms`;
        priceJson.textContent = JSON.stringify(data, null, 2);

        renderPayoffChart(inputs.spot, inputs.strike);
    } catch (err) {
        showError(`Failed to reach /api/price: ${err.message}`);
    }
}

function renderPayoffChart(spot, strike) {
    const svg = document.getElementById("payoffChart");
    const width = 720;
    const height = 280;
    const pad = 34;
    const minS = Math.max(1, Math.min(spot, strike) * 0.5);
    const maxS = Math.max(spot, strike) * 1.5;
    const maxPayoff = Math.max(maxS - strike, strike - minS, 10);

    const toX = (s) => pad + ((s - minS) / (maxS - minS)) * (width - 2 * pad);
    const toY = (v) => height - pad - (v / maxPayoff) * (height - 2 * pad);

    const callPts = [];
    const putPts = [];
    for (let i = 0; i <= 40; i++) {
        const s = minS + (i / 40) * (maxS - minS);
        callPts.push(`${toX(s).toFixed(1)},${toY(Math.max(s - strike, 0)).toFixed(1)}`);
        putPts.push(`${toX(s).toFixed(1)},${toY(Math.max(strike - s, 0)).toFixed(1)}`);
    }

    const spotX = toX(spot).toFixed(1);
    const strikeX = toX(strike).toFixed(1);

    svg.innerHTML = `
        <line x1="${pad}" y1="${height - pad}" x2="${width - pad}" y2="${height - pad}" stroke="rgba(128,128,128,0.35)" stroke-width="1" />
        <line x1="${strikeX}" y1="${pad}" x2="${strikeX}" y2="${height - pad}" stroke="rgba(128,128,128,0.45)" stroke-dasharray="4 4" stroke-width="1" />
        <line x1="${spotX}" y1="${pad}" x2="${spotX}" y2="${height - pad}" stroke="#2f5b3c" stroke-dasharray="2 3" stroke-width="1.6" />
        <polyline fill="none" stroke="#2f5b3c" stroke-width="2.8" points="${callPts.join(" ")}" />
        <polyline fill="none" stroke="#9c4528" stroke-width="2.8" points="${putPts.join(" ")}" />
        <text x="${strikeX}" y="20" fill="currentColor" opacity="0.65" font-size="11" text-anchor="middle">K=${strike.toFixed(1)}</text>
        <text x="${spotX}" y="${height - 10}" fill="#2f5b3c" font-size="11" text-anchor="middle">S=${spot.toFixed(1)}</text>
    `;
}

function renderScenarios() {
    const q = (scenarioSearch.value || "").trim().toLowerCase();
    const filtered = scenarios.filter((s) =>
        s.name.toLowerCase().includes(q) || `s=${s.spot} k=${s.strike}`.includes(q)
    );
    scenarioList.innerHTML = "";
    for (const item of filtered) {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = "fpt-scenario-item";
        btn.innerHTML = `
            <strong>${item.name}</strong>
            <small>S=${item.spot} · K=${item.strike} · T=${item.yearsToMaturity}y · &sigma;=${item.volatility}</small>
        `;
        btn.addEventListener("click", () => {
            applyInputs(item);
            document.getElementById("pricer").scrollIntoView({ behavior: "smooth" });
        });
        scenarioList.appendChild(btn);
    }
    savedCountBadge.textContent = String(scenarios.length);
}

for (const [rangeId, inputId] of RANGE_PAIRS) {
    const rangeEl = document.getElementById(rangeId);
    const inputEl = document.getElementById(inputId);
    rangeEl.addEventListener("input", () => {
        inputEl.value = rangeEl.value;
        calculatePrice();
    });
    inputEl.addEventListener("input", () => {
        const val = parseFloat(inputEl.value);
        if (Number.isFinite(val)) {
            rangeEl.value = val;
            calculatePrice();
        }
    });
}

document.querySelectorAll(".preset-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
        document.querySelectorAll(".preset-btn").forEach((b) => b.setAttribute("aria-pressed", "false"));
        btn.setAttribute("aria-pressed", "true");
        const preset = PRESETS[btn.dataset.preset];
        if (preset) applyInputs(preset);
    });
});

document.querySelectorAll(".fpt-tab").forEach((tab) => {
    tab.addEventListener("click", () => {
        document.querySelectorAll(".fpt-tab").forEach((t) => t.setAttribute("aria-selected", "false"));
        tab.setAttribute("aria-selected", "true");
        const target = tab.dataset.tab;
        ["workbench", "payoff", "api"].forEach((id) => {
            document.getElementById(`tab-${id}`).classList.toggle("hidden", id !== target);
        });
    });
});

document.getElementById("saveScenarioBtn").addEventListener("click", () => {
    const cur = readInputs();
    scenarios.unshift({ name: `Saved S=${cur.spot} / K=${cur.strike}`, ...cur });
    renderScenarios();
});

document.getElementById("themeToggleBtn").addEventListener("click", () => {
    appRoot.dataset.theme = appRoot.dataset.theme === "dark" ? "light" : "dark";
});

document.getElementById("savedNavBtn").addEventListener("click", () => {
    document.getElementById("scenarios").scrollIntoView({ behavior: "smooth" });
});

navHealthPill.addEventListener("click", checkHealth);
document.getElementById("refreshHealthBtn").addEventListener("click", checkHealth);
scenarioSearch.addEventListener("input", renderScenarios);
form.addEventListener("submit", (e) => {
    e.preventDefault();
    calculatePrice();
});
window.addEventListener("scroll", updateCompactNav, { passive: true });

updateCompactNav();
renderScenarios();
checkHealth();
calculatePrice();
