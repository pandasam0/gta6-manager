// Drives the setup page the way a phone would, against the real TV app in the emulator.
import { chromium } from "playwright-core";
import fs from "node:fs";
const [base, out] = process.argv.slice(2);
const log = [];
let fails = 0;
const ok = (n) => log.push("PASS  phone: " + n);
const bad = (n, e) => { fails++; log.push("FAIL  phone: " + n + (e ? " — " + e : "")); };
const browser = await chromium.launch({ channel: "chrome", headless: true });
const ctx = await browser.newContext({ viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true, deviceScaleFactor: 2,
  userAgent: "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1" });
const page = await ctx.newPage();
const errors = [];
page.on("pageerror", (e) => errors.push(String(e)));
page.on("console", (m) => { if (m.type() === "error") errors.push(m.text()); });
const text = (sel) => page.locator(sel).innerText();
const step = async (name, fn) => { try { await fn(); ok(name); } catch (e) { bad(name, String(e.message || e).split("\n")[0]); } };
try {
  await page.goto(base, { waitUntil: "load" });
  await step("page connects to TV", () => page.waitForFunction(() => document.getElementById("conn").textContent.includes("متصل"), null, { timeout: 15000 }));
  await page.screenshot({ path: out + "/10-phone-page.png", fullPage: true });
  await step("Sony sign-in button points to Sony", async () => {
    const h = await page.getAttribute("#psnLogin", "href");
    if (!h || !h.startsWith("https://auth.api.sonyentertainmentnetwork.com/2.0/oauth/authorize") || !h.includes("redirect_uri=https://remoteplay.dl.playstation.net/remoteplay/redirect")) throw new Error(h);
    if ((await page.getAttribute("#psnLogin", "target")) !== "_blank") throw new Error("not a new tab");
  });
  await step("empty paste asks to paste", async () => { await page.click("#psnGo"); await page.waitForFunction(() => document.getElementById("m-psn").textContent.includes("الصق")); });
  await step("paste without code explains", async () => {
    await page.fill("#psnUrl", "https://example.com/no-code");
    await page.click("#psnGo");
    await page.waitForFunction(() => document.getElementById("m-psn").textContent.includes("code"), null, { timeout: 15000 });
  });
  await step("PS5 step waits for PSN first", async () => {
    if (!(await page.isDisabled("#ps5Go"))) throw new Error("button enabled");
    if (!(await text("#m-ps5")).includes("PSN")) throw new Error(await text("#m-ps5"));
  });
  await step("tracker step shows a link code", async () => {
    await page.waitForFunction(() => { const a = document.getElementById("trkGo"); return (a.href && a.href.includes("/link?code=") && !a.hidden) || document.getElementById("m-trk").classList.contains("bad"); }, null, { timeout: 20000 });
    const h = await page.getAttribute("#trkGo", "href");
    if (!h || !h.startsWith("https://gta6-manager.vercel.app/link?code=")) throw new Error("tracker: " + (await text("#m-trk")));
  });
  await step("play button answers", async () => {
    await page.click("#play");
    await page.waitForFunction(() => document.getElementById("m-play").textContent.length > 0, null, { timeout: 10000 });
    await page.waitForTimeout(5000);
    const t = await text("#m-play");
    if (!t.includes("PS5") && !t.includes("PSN") && !t.includes("سجّل") && !t.includes("سجل")) throw new Error(t);
    log.push("INFO  phone: play message = " + t);
  });
  await step("overlay button asks the TV", async () => {
    const r = await page.evaluate(async () => (await fetch("api/overlay", { method: "POST", body: "{}" })).json());
    if (r.ok !== true) throw new Error(JSON.stringify(r));
  });
  await page.screenshot({ path: out + "/11-phone-page-after.png", fullPage: true });
  await step("no script errors on the page", async () => { if (errors.length) throw new Error(errors.join(" | ")); });
} catch (e) { bad("unexpected", String(e)); }
await browser.close();
fs.appendFileSync(out + "/results.txt", log.join("\n") + "\n");
console.log(log.join("\n"));
process.exit(fails ? 1 : 0);
