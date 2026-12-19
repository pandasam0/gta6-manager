// The phone's side of a full simulated setup, against the real TV app running in the emulator.
// Steps that need the TV remote or the PS5 are done through adb (marked "TV:" or "simulated").
import { chromium } from "playwright-core";
import { execSync } from "node:child_process";
import fs from "node:fs";
const [base, out, mock, framesDir] = process.argv.slice(2);
const PKG = "app.gtavi.companion";
const log = [];
let fails = 0;
const ok = (n) => log.push("PASS  phone: " + n);
const bad = (n, e) => { fails++; log.push("FAIL  phone: " + n + (e ? " — " + e : "")); };
const sh = (c) => execSync(c, { encoding: "utf8", timeout: 60000 });
// Foreground queue: on a cold emulator the background broadcast queue can sit behind boot-time receivers for over a minute.
// One retry, because a hook that never ran is a test-rig hiccup, not an app failure (the app's own log shows whether it ran).
const hook = (cmd, v = "") => {
  const c = `adb shell am broadcast --receiver-foreground -a ${PKG}.TEST -n ${PKG}/.debug.TestHookReceiver --es cmd ${cmd} --es value '${v}'`;
  try { return execSync(c, { encoding: "utf8", timeout: 90000 }); } catch (e) { log.push("NOTE  phone: hook " + cmd + " retried: " + String(e.message || e).split("\n")[0]); return execSync(c, { encoding: "utf8", timeout: 90000 }); }
};
const tvShot = (name) => { try { fs.writeFileSync(`${out}/${name}.png`, execSync("adb exec-out screencap -p", { maxBuffer: 64 << 20 })); } catch {} };
const browser = await chromium.launch({ channel: "chrome", headless: true });
const ctx = await browser.newContext({ viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true, deviceScaleFactor: 2,
  userAgent: "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1" });
const page = await ctx.newPage();
const errors = [];
page.on("pageerror", (e) => errors.push(String(e)));
page.on("console", (m) => { if (m.type() === "error") errors.push(m.text()); });
const text = (sel) => page.locator(sel).innerText();
const waitText = (sel, re, ms = 20000) => page.waitForFunction(([s, r]) => new RegExp(r).test(document.querySelector(s).textContent), [sel, re.source], { timeout: ms });
const visible = (sel, ms = 20000) => page.waitForSelector(sel, { state: "visible", timeout: ms });
const step = async (name, fn) => { const t = Date.now(); try { await fn(); ok(`${name} (${Date.now() - t} ms)`); } catch (e) { bad(name, String(e.message || e).split("\n")[0]); } };
try {
  // Point the app at the mock services again (in-memory setting), so nothing here can reach the real Sony or tracker.
  if (!/data="ok"/.test(hook("mock_base", "http://10.0.2.2:18080"))) throw new Error("app not pointed at the mocks: stopping");
  await page.goto(base, { waitUntil: "load" });
  await step("page connects to the TV", () => waitText("#conn", /متصل/, 15000));
  await page.screenshot({ path: out + "/02-phone-start.png", fullPage: true });

  // 1. PSN (mock Sony token service; the real Sony page is never opened here)
  await step("Sony button opens Sony's real sign-in page in a new tab", async () => {
    const h = await page.getAttribute("#psnLogin", "href");
    if (!h?.startsWith("https://auth.api.sonyentertainmentnetwork.com/2.0/oauth/authorize") || !h.includes("redirect_uri=https://remoteplay.dl.playstation.net/remoteplay/redirect") || (await page.getAttribute("#psnLogin", "target")) !== "_blank") throw new Error(h);
  });
  await step("empty paste asks to paste", async () => { await page.click("#psnGo"); await waitText("#m-psn", /الصق/); });
  await step("paste without a code is explained", async () => { await page.fill("#psnUrl", "https://example.com/x"); await page.click("#psnGo"); await waitText("#m-psn", /code/); });
  await step("expired code is explained", async () => { await page.fill("#psnUrl", "https://remoteplay.dl.playstation.net/remoteplay/redirect?code=OLD123&cid=1"); await page.click("#psnGo"); await waitText("#m-psn", /سوني/); });
  await step("PS5 step waits for PSN", async () => { if (!(await page.isDisabled("#ps5Go"))) throw new Error("enabled"); });
  await step("PSN linked with the pasted redirect link (mock Sony)", async () => {
    await page.fill("#psnUrl", "https://remoteplay.dl.playstation.net/remoteplay/redirect?code=MOCK-OK-" + Date.now() + "&cid=abc");
    await page.click("#psnGo"); await waitText("#m-psn", /تم ربط/); await visible("#psnDone");
  });

  // 2. PS5 registration: the PIN handshake is Sony's encrypted protocol, so the registration itself is simulated.
  await step("PS5 step unlocked after PSN", async () => { await page.waitForFunction(() => !document.getElementById("ps5Go").disabled, null, { timeout: 8000 }); if ((await text("#m-ps5")).includes("PSN")) throw new Error("stale note"); });
  await step("short PIN rejected on the phone", async () => { await page.fill("#pin", "1234567"); await page.click("#ps5Go"); await waitText("#m-ps5", /8/); });
  await step("PS5 registered (simulated) shows on the phone", async () => { if (!/ok/.test(hook("fake_registration", "10.0.2.2"))) throw new Error("hook"); await visible("#ps5Done", 10000); await waitText("#ps5Done", /MockPS5/); });

  // 3. Tracker pairing (the mock tracker approves only when the test "approves on the website")
  await step("tracker link shown with a code", async () => {
    await page.waitForFunction(() => { const a = document.getElementById("trkGo"); return !a.hidden && a.href.includes("/link?code="); }, null, { timeout: 20000 });
    if (!(await page.getAttribute("#trkGo", "href")).startsWith("https://gta6-manager.vercel.app/link?code=MOCK")) throw new Error(await page.getAttribute("#trkGo", "href"));
  });
  await step("tracker linked after approval", async () => {
    await fetch(mock + "/__approve", { method: "POST" });   // stands in for approving on the tracker website
    await visible("#trkDone", 25000);
  });

  await step("second screen: progress and next goal (mock tracker data)", async () => {
    await page.click("#progGo");
    await waitText("#pPct", /%/, 15000);
    const pct = await text("#pPct"), nxt = await text("#pNext");
    // The game's own figure from the tracker (mock: 77.4%) wins over the counter ratio (would be 55.0%).
    if (!/^77\.4%$/.test(pct.trim())) throw new Error("percent " + pct);
    if (!nxt.includes("من شاشة اللعبة")) throw new Error("source: " + nxt);
    if (!nxt.includes("المقتنيات") || !nxt.includes("3")) throw new Error(nxt); // closest to done: 3 left
    if (!(await page.getAttribute("#pMap", "href")).endsWith("gta6-manager.vercel.app/#map")) throw new Error("map link");
    const g = (await text("#pGuide")).trim();   // 100% / platinum guide built into the TV app
    if (!/الكؤوس: \d+ \/ \d+/.test(g) || !g.includes("100%")) throw new Error("guide: " + g.slice(0, 120));
    await page.screenshot({ path: out + "/04b-phone-second-screen.png", fullPage: true });
    await page.click("#progGo");
  });

  // 4. Overlay permission: the phone opens the setting on the TV; the switch itself is a TV-remote press (done via adb here).
  await step("overlay button opens the TV setting", async () => {
    const r = await page.evaluate(async () => (await fetch("api/overlay", { method: "POST", body: "{}" })).json());
    if (!r.ok) throw new Error(JSON.stringify(r));
    await new Promise((s) => setTimeout(s, 2500)); tvShot("03-tv-overlay-setting");
    const top = sh("adb shell dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity'");
    if (!/settings/i.test(top)) throw new Error(top.trim());
  });
  sh(`adb shell appops set ${PKG} SYSTEM_ALERT_WINDOW allow`); sh("adb shell input keyevent KEYCODE_BACK");
  await step("overlay permission seen on the phone", () => visible("#ovDone", 10000));
  await page.screenshot({ path: out + "/04-phone-all-linked.png", fullPage: true });
  await step("HDMI input picker present", async () => { if ((await page.locator("#input option").count()) < 1) throw new Error("none"); });

  // 5. افتح اللعبة: wakes the mock PS5, starts the stream (recorded frames stand in for Remote Play video)
  await step("test: recorded frames loaded into the app (stand-in for the PS5 video)", async () => { const r = hook("replay", framesDir); if (!/data="ok"/.test(r)) throw new Error(r.trim()); });
  await step("play: phone button answers", async () => { await page.click("#play"); await waitText("#m-play", /.+/, 10000); });
  await step("play: PS5 woken with the right credential", async () => {
    const end = Date.now() + 40000;
    while (Date.now() < end) { const s = await (await fetch(mock + "/__state")).json(); if (s.awake) return; await new Promise((r) => setTimeout(r, 1000)); }
    throw new Error("mock PS5 never woke");
  });
  await step("play: stream connected", () => waitText("#st", /متصل بالـ PS5/, 45000));

  // 6. Translation: live view on the phone, overlay on the TV
  await page.click("#liveGo");
  await step("live Arabic subtitle on the phone", () => page.waitForFunction(() => /[\u0600-\u06FF]{3}/.test(document.getElementById("liveAr").textContent) && !document.getElementById("liveAr").textContent.includes("بانتظار") && !document.getElementById("liveAr").textContent.includes("نموذج"), null, { timeout: 150000 }));
  await page.screenshot({ path: out + "/05-phone-live-subtitle.png" });
  tvShot("06-tv-overlay-subtitle");
  await new Promise((r) => setTimeout(r, 6000)); tvShot("07-tv-overlay-later");
  await page.click("#liveX");
  await step("no script errors on the page", async () => { if (errors.length) throw new Error(errors.join(" | ")); });
} catch (e) { bad("unexpected", String(e)); }
await browser.close();
fs.appendFileSync(out + "/results.txt", log.join("\n") + "\n");
console.log(log.join("\n"));
process.exit(fails ? 1 : 0);
