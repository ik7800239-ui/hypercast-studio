(function () {
  "use strict";

  const FIREBASE_RTDB = "https://jarvis-8381b-default-rtdb.firebaseio.com";
  const ICE_SERVERS = [
    { urls: "stun:stun.l.google.com:19302" },
    { urls: "stun:stun1.l.google.com:19302" }
  ];

  // ── 1. 60FPS GPU Shockwave & Neon Particle Engine ──────────────────────────
  const fxCanvas = document.getElementById("fx-canvas");
  const fxCtx = fxCanvas.getContext("2d");
  const particles = [];
  const ripples = [];

  function resizeFx() {
    fxCanvas.width = window.innerWidth;
    fxCanvas.height = window.innerHeight;
  }
  window.addEventListener("resize", resizeFx);
  resizeFx();

  function spawnFx(x, y, color = "#22d3ee", count = 14) {
    ripples.push({ x, y, r: 4, maxR: 48, alpha: 0.9, color });
    for (let i = 0; i < count; i++) {
      const a = (Math.PI * 2 * i) / count + (Math.random() - 0.5) * 0.4;
      const spd = 2.0 + Math.random() * 4.5;
      particles.push({
        x, y,
        vx: Math.cos(a) * spd,
        vy: Math.sin(a) * spd,
        life: 1.0,
        size: 1.8 + Math.random() * 2.4,
        color
      });
    }
  }

  function tickFx() {
    fxCtx.clearRect(0, 0, fxCanvas.width, fxCanvas.height);
    for (let i = ripples.length - 1; i >= 0; i--) {
      const rp = ripples[i];
      rp.r += 2.8;
      rp.alpha -= 0.045;
      if (rp.alpha <= 0) { ripples.splice(i, 1); continue; }
      fxCtx.beginPath();
      fxCtx.arc(rp.x, rp.y, rp.r, 0, Math.PI * 2);
      fxCtx.strokeStyle = rp.color;
      fxCtx.globalAlpha = rp.alpha;
      fxCtx.lineWidth = 2;
      fxCtx.stroke();
    }
    for (let i = particles.length - 1; i >= 0; i--) {
      const p = particles[i];
      p.x += p.vx;
      p.y += p.vy;
      p.vx *= 0.93;
      p.vy *= 0.93;
      p.life -= 0.042;
      if (p.life <= 0) { particles.splice(i, 1); continue; }
      fxCtx.globalAlpha = p.life;
      fxCtx.fillStyle = p.color;
      fxCtx.beginPath();
      fxCtx.arc(p.x, p.y, p.size, 0, Math.PI * 2);
      fxCtx.fill();
    }
    fxCtx.globalAlpha = 1;
    requestAnimationFrame(tickFx);
  }
  requestAnimationFrame(tickFx);

  document.addEventListener("pointerdown", (e) => {
    spawnFx(e.clientX, e.clientY, e.button === 2 ? "#ec4899" : "#22d3ee", 12);
  }, { passive: true });

  // ── 2. Keymap Presets & State ──────────────────────────────────────────────
  const PRESETS = {
    fps: [
      { id: "dpad", type: "dpad", label: "WASD", key: "WASD", x: 0.22, y: 0.74, size: 128, opacity: 82 },
      { id: "aim", type: "aim", label: "AIM", key: "MOUSE", x: 0.70, y: 0.50, size: 138, opacity: 65 },
      { id: "fire", type: "btn", label: "FIRE", key: "MouseLeft", x: 0.84, y: 0.72, size: 70, opacity: 88 },
      { id: "scope", type: "btn", label: "SCOPE", key: "MouseRight", x: 0.86, y: 0.48, size: 58, opacity: 85 },
      { id: "jump", type: "btn", label: "JUMP", key: "Space", x: 0.88, y: 0.85, size: 56, opacity: 85 },
      { id: "crouch", type: "btn", label: "CROUCH", key: "KeyC", x: 0.73, y: 0.86, size: 52, opacity: 85 },
      { id: "reload", type: "btn", label: "RELOAD", key: "KeyR", x: 0.62, y: 0.86, size: 50, opacity: 85 },
      { id: "sprint", type: "btn", label: "RUN", key: "ShiftLeft", x: 0.22, y: 0.45, size: 48, opacity: 80 }
    ],
    moba: [
      { id: "dpad", type: "dpad", label: "WASD", key: "WASD", x: 0.22, y: 0.75, size: 130, opacity: 85 },
      { id: "atk", type: "btn", label: "ATK", key: "Space", x: 0.85, y: 0.80, size: 72, opacity: 90 },
      { id: "s1", type: "btn", label: "Q", key: "KeyQ", x: 0.70, y: 0.84, size: 54, opacity: 86 },
      { id: "s2", type: "btn", label: "E", key: "KeyE", x: 0.75, y: 0.68, size: 54, opacity: 86 },
      { id: "s3", type: "btn", label: "R", key: "KeyR", x: 0.86, y: 0.61, size: 56, opacity: 86 }
    ],
    clean: []
  };

  const $ = (id) => document.getElementById(id);
  const state = {
    code: "",
    demoMode: false,
    pc: null,
    dc: null,
    iceSeen: new Set(),
    pollTimer: null,
    editMode: false,
    presetName: localStorage.getItem("hc_preset") || "fps",
    nodes: [],
    selectedId: null,
    rebinding: false,
    heldKeys: new Set(),
    mouseDownMain: false,
    aimPos: { x: 0.70, y: 0.50 },
    aimActive: false,
    aimIdleTimer: null,
    lastPingAt: 0,
    demoAngle: 0
  };

  function loadPreset(name) {
    state.presetName = name;
    localStorage.setItem("hc_preset", name);
    const saved = localStorage.getItem(`hc_nodes_${name}`);
    try {
      state.nodes = saved ? JSON.parse(saved) : JSON.parse(JSON.stringify(PRESETS[name] || PRESETS.fps));
    } catch {
      state.nodes = JSON.parse(JSON.stringify(PRESETS[name] || PRESETS.fps));
    }
    state.selectedId = null;
    renderHud();
  }

  function saveNodes() {
    localStorage.setItem(`hc_nodes_${state.presetName}`, JSON.stringify(state.nodes));
  }

  // ── 3. Visual Keymapper HUD Rendering + Drag/Resize ────────────────────────
  function renderHud() {
    const hud = $("hud-overlay");
    hud.innerHTML = "";
    state.nodes.forEach((n) => {
      const el = document.createElement("div");
      el.className = "kmap-node" +
        (n.type === "dpad" ? " dpad" : n.type === "aim" ? " aim" : "") +
        (state.editMode ? " editing" : "") +
        (state.selectedId === n.id ? " selected" : "");
      el.dataset.id = n.id;
      el.style.left = `${n.x * 100}%`;
      el.style.top = `${n.y * 100}%`;
      el.style.width = `${n.size}px`;
      el.style.height = `${n.size}px`;
      el.style.opacity = `${(n.opacity || 85) / 100}`;
      el.innerHTML = `<span>${n.label}</span><span class="kmap-sub">${n.key}</span>`;

      if (state.editMode) {
        el.onpointerdown = (ev) => {
          ev.stopPropagation();
          selectNode(n.id);
          const rect = hud.getBoundingClientRect();
          const move = (mv) => {
            n.x = Math.max(0.05, Math.min(0.95, (mv.clientX - rect.left) / rect.width));
            n.y = Math.max(0.05, Math.min(0.95, (mv.clientY - rect.top) / rect.height));
            el.style.left = `${n.x * 100}%`;
            el.style.top = `${n.y * 100}%`;
          };
          const up = () => {
            window.removeEventListener("pointermove", move);
            window.removeEventListener("pointerup", up);
            saveNodes();
          };
          window.addEventListener("pointermove", move);
          window.addEventListener("pointerup", up);
        };
      }
      hud.appendChild(el);
    });
    updateInspector();
  }

  function selectNode(id) {
    state.selectedId = id;
    renderHud();
  }

  function updateInspector() {
    const insp = $("node-inspector");
    const node = state.nodes.find((x) => x.id === state.selectedId);
    if (!state.editMode || !node) {
      insp.classList.add("hidden");
      return;
    }
    insp.classList.remove("hidden");
    $("btn-rebind").textContent = state.rebinding ? "Press Key..." : node.key;
    $("rng-size").value = node.size;
    $("lbl-size").textContent = `${node.size}px`;
    $("rng-opacity").value = node.opacity || 85;
    $("lbl-opacity").textContent = `${node.opacity || 85}%`;
  }

  // ── 4. Multi-Touch Binary/JSON DataChannel Input Engine ────────────────────
  function sendPacket(obj) {
    if (state.dc && state.dc.readyState === "open") {
      try { state.dc.send(JSON.stringify(obj)); } catch {}
    }
  }

  function flushMultiTouchState() {
    // Build compact simultaneous active touch pointers [slotId, xNorm, yNorm, down]
    const ptrs = [];
    let dpadVx = 0, dpadVy = 0;
    const dpadNode = state.nodes.find((n) => n.type === "dpad");

    if (dpadNode) {
      if (state.heldKeys.has("KeyW") || state.heldKeys.has("ArrowUp")) dpadVy -= 1;
      if (state.heldKeys.has("KeyS") || state.heldKeys.has("ArrowDown")) dpadVy += 1;
      if (state.heldKeys.has("KeyA") || state.heldKeys.has("ArrowLeft")) dpadVx -= 1;
      if (state.heldKeys.has("KeyD") || state.heldKeys.has("ArrowRight")) dpadVx += 1;
      const dEl = document.querySelector(`.kmap-node[data-id="${dpadNode.id}"]`);
      if (dpadVx !== 0 || dpadVy !== 0) {
        const len = Math.hypot(dpadVx, dpadVy) || 1;
        const rad = 0.085;
        ptrs.push([
          1,
          Math.max(0.02, Math.min(0.98, dpadNode.x + (dpadVx / len) * rad)),
          Math.max(0.02, Math.min(0.98, dpadNode.y + (dpadVy / len) * rad * 0.65)),
          1
        ]);
        if (dEl) dEl.classList.add("active");
      } else if (dEl) {
        dEl.classList.remove("active");
      }
    }

    let slot = 2;
    for (const n of state.nodes) {
      if (n.type !== "btn") continue;
      const isDown = state.heldKeys.has(n.key);
      const el = document.querySelector(`.kmap-node[data-id="${n.id}"]`);
      if (isDown) {
        ptrs.push([slot, n.x, n.y, 1]);
        if (el) el.classList.add("active");
      } else if (el) {
        el.classList.remove("active");
      }
      slot++;
      if (slot > 8) break;
    }

    if (state.aimActive) {
      ptrs.push([9, state.aimPos.x, state.aimPos.y, 1]);
    }
    sendPacket({ t: "ptrs", p: ptrs });
  }

  function normVideoCoords(clientX, clientY) {
    const vp = $("phone-viewport").getBoundingClientRect();
    return {
      x: Math.max(0, Math.min(1, (clientX - vp.left) / vp.width)),
      y: Math.max(0, Math.min(1, (clientY - vp.top) / vp.height))
    };
  }

  // Direct mouse touch + FPS Pointer Lock look
  const vpEl = $("phone-viewport");
  vpEl.addEventListener("contextmenu", (e) => e.preventDefault());

  vpEl.addEventListener("pointerdown", (e) => {
    if (state.editMode) return;
    if (document.pointerLockElement === vpEl) {
      const key = e.button === 2 ? "MouseRight" : "MouseLeft";
      state.heldKeys.add(key);
      flushMultiTouchState();
      return;
    }
    state.mouseDownMain = true;
    const pt = normVideoCoords(e.clientX, e.clientY);
    sendPacket({ t: "touch", a: 0, x: pt.x, y: pt.y });
  });

  window.addEventListener("pointermove", (e) => {
    if (document.pointerLockElement === vpEl) {
      const aimNode = state.nodes.find((n) => n.type === "aim") || { x: 0.70, y: 0.50 };
      if (!state.aimActive) {
        state.aimActive = true;
        state.aimPos = { x: aimNode.x, y: aimNode.y };
      }
      state.aimPos.x += e.movementX * 0.0016;
      state.aimPos.y += e.movementY * 0.0012;
      // Re-center gracefully if swipe hits boundary for infinite 360 turn
      if (state.aimPos.x < 0.36 || state.aimPos.x > 0.94 || state.aimPos.y < 0.16 || state.aimPos.y > 0.84) {
        state.aimActive = false;
        flushMultiTouchState();
        state.aimPos = { x: aimNode.x, y: aimNode.y };
        state.aimActive = true;
      }
      flushMultiTouchState();
      clearTimeout(state.aimIdleTimer);
      state.aimIdleTimer = setTimeout(() => {
        state.aimActive = false;
        flushMultiTouchState();
      }, 120);
      return;
    }
    if (!state.mouseDownMain || state.editMode) return;
    const pt = normVideoCoords(e.clientX, e.clientY);
    sendPacket({ t: "touch", a: 2, x: pt.x, y: pt.y });
  });

  window.addEventListener("pointerup", (e) => {
    if (document.pointerLockElement === vpEl) {
      const key = e.button === 2 ? "MouseRight" : "MouseLeft";
      state.heldKeys.delete(key);
      flushMultiTouchState();
      return;
    }
    if (!state.mouseDownMain) return;
    state.mouseDownMain = false;
    const pt = normVideoCoords(e.clientX, e.clientY);
    sendPacket({ t: "touch", a: 1, x: pt.x, y: pt.y });
  });

  vpEl.addEventListener("wheel", (e) => {
    if ($("arena-screen").classList.contains("hidden")) return;
    e.preventDefault();
    const pt = normVideoCoords(e.clientX, e.clientY);
    sendPacket({ t: "scroll", x: pt.x, y: pt.y, dy: e.deltaY > 0 ? -1 : 1 });
  }, { passive: false });

  window.addEventListener("keydown", (e) => {
    if ($("arena-screen").classList.contains("hidden")) return;
    if (state.rebinding && state.selectedId) {
      e.preventDefault();
      const node = state.nodes.find((x) => x.id === state.selectedId);
      if (node) {
        node.key = e.code;
        if (node.label === "KEY") node.label = e.code.replace("Key", "");
        saveNodes();
      }
      state.rebinding = false;
      renderHud();
      return;
    }
    if (e.code === "F1") {
      e.preventDefault();
      togglePointerLock();
      return;
    }
    if (e.repeat) return; // Zero repeat spam!
    if (!state.editMode) {
      const bound = state.nodes.some((n) => n.key === e.code || (n.type === "dpad" && ["KeyW","KeyA","KeyS","KeyD","ArrowUp","ArrowDown","ArrowLeft","ArrowRight"].includes(e.code)));
      if (bound) {
        e.preventDefault();
        state.heldKeys.add(e.code);
        const match = state.nodes.find((n) => n.key === e.code);
        if (match) {
          const vp = vpEl.getBoundingClientRect();
          spawnFx(vp.left + match.x * vp.width, vp.top + match.y * vp.height, "#22d3ee", 10);
        }
        flushMultiTouchState();
      }
    }
  });

  window.addEventListener("keyup", (e) => {
    if (state.heldKeys.delete(e.code)) {
      flushMultiTouchState();
    }
  });

  function togglePointerLock() {
    if (document.pointerLockElement === vpEl) {
      document.exitPointerLock();
    } else if (vpEl.requestPointerLock) {
      vpEl.requestPointerLock();
    }
  }
  document.addEventListener("pointerlockchange", () => {
    const locked = document.pointerLockElement === vpEl;
    $("fps-crosshair").classList.toggle("hidden", !locked);
    $("btn-fps-lock").textContent = locked ? "Unlock Mouse (F1 / Esc)" : "FPS Mouse Lock (F1)";
  });

  // ── 5. WebRTC P2P + Firebase RTDB Signaling ────────────────────────────────
  async function fbPut(path, data) {
    await fetch(`${FIREBASE_RTDB}/${path}.json`, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(data)
    });
  }
  async function fbPost(path, data) {
    await fetch(`${FIREBASE_RTDB}/${path}.json`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(data)
    });
  }
  async function fbGet(path) {
    const r = await fetch(`${FIREBASE_RTDB}/${path}.json`);
    return r.ok ? r.json() : null;
  }

  function setLoaderStage(stageIdx, subTxt) {
    $("loader-sub").textContent = subTxt;
    ["st-pair", "st-ice", "st-stream"].forEach((id, i) => {
      $(id).classList.toggle("active", i <= stageIdx);
    });
  }

  async function startPairing(rawCode) {
    const clean = rawCode.replace(/\D/g, "").slice(0, 6);
    if (clean.length !== 6) {
      $("code-input").focus();
      return;
    }
    state.code = clean;
    state.demoMode = false;
    state.iceSeen.clear();
    $("loader-code-badge").textContent = clean.slice(0, 3) + "-" + clean.slice(3);
    $("loader-overlay").classList.remove("hidden");
    setLoaderStage(0, "Checking phone offer in Firebase...");

    const pc = new RTCPeerConnection({ iceServers: ICE_SERVERS });
    state.pc = pc;

    // Receive video track & open ultra-fast unordered UDP DataChannel
    pc.ontrack = (ev) => {
      const vid = $("remote-video");
      if (ev.streams && ev.streams[0]) vid.srcObject = ev.streams[0];
      else vid.srcObject = new MediaStream([ev.track]);
      vid.classList.remove("hidden");
      $("demo-canvas").classList.add("hidden");
      setLoaderStage(2, "1080p60 Video Locked! Launching Arena...");
      setTimeout(() => {
        $("loader-overlay").classList.add("hidden");
        enterArena();
      }, 380);
    };

    const dc = pc.createDataChannel("ctrl", { ordered: false, maxRetransmits: 0 });
    state.dc = dc;
    dc.onopen = () => {
      sendPacket({
        t: "cfg",
        res: $("sel-res").value,
        fps: Number($("sel-fps").value),
        bitrate: Number($("sel-bitrate").value)
      });
      setInterval(() => {
        if (state.dc && state.dc.readyState === "open") {
          state.lastPingAt = performance.now();
          sendPacket({ t: "ping" });
        }
      }, 2000);
    };
    dc.onmessage = (ev) => {
      try {
        const msg = JSON.parse(ev.data);
        if (msg.t === "pong") {
          $("t-ping").textContent = `${Math.max(1, Math.round(performance.now() - state.lastPingAt))} ms`;
        }
      } catch {}
    };

    pc.onicecandidate = (ev) => {
      if (ev.candidate) {
        fbPost(`hypercast_rooms/${clean}/web_ice`, ev.candidate.toJSON()).catch(() => {});
      }
    };

    pc.onconnectionstatechange = () => {
      if (pc.connectionState === "connected") {
        $("t-mode").textContent = "P2P DIRECT";
        clearInterval(state.pollTimer);
      } else if (pc.connectionState === "failed" || pc.connectionState === "disconnected") {
        $("arena-status").textContent = `Connection ${pc.connectionState} — recheck phone app.`;
      }
    };

    // Wait for Android phone's SDP Offer on Firebase room
    let answerSent = false;
    state.pollTimer = setInterval(async () => {
      try {
        const room = await fbGet(`hypercast_rooms/${clean}`);
        if (!room) {
          setLoaderStage(0, `Phone par HyperCast khol ke Code ${clean} generate karo...`);
          return;
        }
        if (room.offer && !answerSent) {
          answerSent = true;
          setLoaderStage(1, "Phone mila! WebRTC P2P ICE Direct Link ban raha hai...");
          await pc.setRemoteDescription(new RTCSessionDescription(room.offer));
          const ans = await pc.createAnswer();
          await pc.setLocalDescription(ans);
          await fbPut(`hypercast_rooms/${clean}/answer`, { type: ans.type, sdp: ans.sdp });
        }
        if (room.phone_ice && answerSent) {
          for (const [k, cand] of Object.entries(room.phone_ice)) {
            if (state.iceSeen.has(k) || !cand) continue;
            state.iceSeen.add(k);
            try { await pc.addIceCandidate(new RTCIceCandidate(cand)); } catch {}
          }
        }
      } catch {}
    }, 650);
  }

  function enterArena() {
    $("connect-screen").classList.add("hidden");
    $("arena-screen").classList.remove("hidden");
    $("telemetry-strip").classList.remove("hidden");
    $("sel-preset").value = state.presetName;
    loadPreset(state.presetName);
    startTelemetryLoop();
  }

  function startTelemetryLoop() {
    const vid = $("remote-video");
    setInterval(() => {
      if (state.demoMode) {
        $("t-res").textContent = "1080x2340 (DEMO)";
        $("t-fps").textContent = "60 FPS";
        $("t-ping").textContent = "18 ms";
        return;
      }
      if (vid.videoWidth > 0) {
        $("t-res").textContent = `${vid.videoWidth}x${vid.videoHeight}`;
        vpEl.classList.toggle("landscape", vid.videoWidth > vid.videoHeight);
      }
      $("t-fps").textContent = `${$("sel-fps").value} FPS`;
    }, 1000);
  }

  // Interactive Keymapper Sandbox Demo (when testing without phone connected)
  function startDemoArena() {
    state.demoMode = true;
    $("loader-code-badge").textContent = "DEMO";
    $("loader-overlay").classList.remove("hidden");
    setLoaderStage(1, "Booting Motion-Graphics Keymapper Arena...");
    setTimeout(() => {
      setLoaderStage(2, "60 FPS Demo Locked!");
      setTimeout(() => {
        $("loader-overlay").classList.add("hidden");
        $("remote-video").classList.add("hidden");
        const dc = $("demo-canvas");
        dc.classList.remove("hidden");
        enterArena();
        const dctx = dc.getContext("2d");
        const loop = () => {
          if (!state.demoMode) return;
          dc.width = 540; dc.height = 1170;
          state.demoAngle += 0.03;
          const g = dctx.createLinearGradient(0, 0, 540, 1170);
          g.addColorStop(0, "#091326"); g.addColorStop(1, "#05070e");
          dctx.fillStyle = g; dctx.fillRect(0, 0, 540, 1170);
          dctx.strokeStyle = "rgba(34,211,238,0.16)";
          for (let y = (state.demoAngle * 40) % 60; y < 1170; y += 60) {
            dctx.beginPath(); dctx.moveTo(0, y); dctx.lineTo(540, y); dctx.stroke();
          }
          dctx.fillStyle = "#22d3ee"; dctx.font = "bold 24px sans-serif"; dctx.textAlign = "center";
          dctx.fillText("HYPERCAST 1080p60 SANDBOX", 270, 210);
          dctx.fillStyle = "#94a3b8"; dctx.font = "16px sans-serif";
          dctx.fillText("Test WASD + Space + F1 Aim + Edit Keymap", 270, 248);
          requestAnimationFrame(loop);
        };
        requestAnimationFrame(loop);
      }, 360);
    }, 450);
  }

  // ── 6. Wire UI Events ──────────────────────────────────────────────────────
  $("pair-form").onsubmit = (e) => {
    e.preventDefault();
    startPairing($("code-input").value);
  };
  $("code-input").oninput = (e) => {
    const d = e.target.value.replace(/\D/g, "").slice(0, 6);
    e.target.value = d.length > 3 ? `${d.slice(0, 3)}-${d.slice(3)}` : d;
  };
  $("btn-cancel-connect").onclick = () => {
    clearInterval(state.pollTimer);
    if (state.pc) { try { state.pc.close(); } catch {} state.pc = null; }
    $("loader-overlay").classList.add("hidden");
  };
  $("btn-open-demo").onclick = startDemoArena;
  $("btn-fps-lock").onclick = togglePointerLock;
  $("btn-edit-map").onclick = () => {
    state.editMode = !state.editMode;
    $("btn-edit-map").textContent = state.editMode ? "Done Editing Keymap" : "Edit Keymap Layout";
    $("edit-palette").classList.toggle("hidden", !state.editMode);
    renderHud();
  };
  $("btn-stealth").onclick = () => sendPacket({ t: "stealth" });
  $("sel-preset").onchange = (e) => loadPreset(e.target.value);
  $("btn-add-key").onclick = () => {
    const id = `k_${Date.now()}`;
    state.nodes.push({ id, type: "btn", label: "KEY", key: "KeyF", x: 0.50, y: 0.50, size: 58, opacity: 86 });
    saveNodes(); selectNode(id);
  };
  $("btn-add-dpad").onclick = () => {
    const id = `dp_${Date.now()}`;
    state.nodes.push({ id, type: "dpad", label: "WASD", key: "WASD", x: 0.25, y: 0.72, size: 128, opacity: 82 });
    saveNodes(); selectNode(id);
  };
  $("btn-add-aim").onclick = () => {
    const id = `aim_${Date.now()}`;
    state.nodes.push({ id, type: "aim", label: "AIM", key: "MOUSE", x: 0.72, y: 0.50, size: 138, opacity: 68 });
    saveNodes(); selectNode(id);
  };
  $("btn-reset-map").onclick = () => {
    localStorage.removeItem(`hc_nodes_${state.presetName}`);
    loadPreset(state.presetName);
  };
  $("btn-rebind").onclick = () => { state.rebinding = true; updateInspector(); };
  $("rng-size").oninput = (e) => {
    const n = state.nodes.find((x) => x.id === state.selectedId);
    if (n) { n.size = Number(e.target.value); saveNodes(); renderHud(); }
  };
  $("rng-opacity").oninput = (e) => {
    const n = state.nodes.find((x) => x.id === state.selectedId);
    if (n) { n.opacity = Number(e.target.value); saveNodes(); renderHud(); }
  };
  $("btn-del-node").onclick = () => {
    state.nodes = state.nodes.filter((x) => x.id !== state.selectedId);
    state.selectedId = null; saveNodes(); renderHud();
  };
  document.querySelectorAll("[data-nav]").forEach((b) => {
    b.onclick = () => sendPacket({ t: "nav", act: b.dataset.nav });
  });
  $("btn-fullscreen").onclick = () => {
    if (!document.fullscreenElement) $("stage-wrap").requestFullscreen?.();
    else document.exitFullscreen?.();
  };
  $("btn-disconnect").onclick = () => {
    state.demoMode = false;
    clearInterval(state.pollTimer);
    if (state.pc) { try { state.pc.close(); } catch {} state.pc = null; }
    $("arena-screen").classList.add("hidden");
    $("telemetry-strip").classList.add("hidden");
    $("connect-screen").classList.remove("hidden");
  };
})();
