# GTA VI Ultimate Tracker: research report

Researcher: Game Data Researcher (automated). Date: 2026-12-15. All web access was through WebSearch and WebFetch; the shell proxy was not used and no attempt was made to get around it.
Confidence scale: official / confirmed / cross_checked (2 or more independent sources agree) / single_source / community_report / unverified.
Caveat: WebFetch returns a summary written by a model, not the raw page. Trophy descriptions below are therefore **paraphrased**, not the exact in-game strings.

---

## 1. PS5 trophy list (55)

**Findings**
- Total: **55** = 1 Platinum, 2 Gold, 6 Silver, 46 Bronze. All offline, 0 missable (PowerPyx). **cross_checked** (PowerPyx, Gameleap, OfZenAndComputing).
- Platinum: "Vice Got a Price!" **cross_checked**.
- **Every one of the 55 `name_en` values on `kind == 'trophy'` objectives in `data/seed/seed.json` matches the published names exactly.** None are missing, none are extra, and the spelling matches (including "T**s Ass Drug Money", "In The Beginning…", "You WAiNKer!", "DWNFALL"). The censored "T**s" is how the sources print it too.
- The seed has **no grade and no description** on any trophy. The grades below are proposed for the seed.

| Grade | Trophies |
|---|---|
| Platinum | Vice Got a Price! (earn all other trophies) |
| Gold | You Gotta Know When to Get Off (finish the final mission / Chapter 5); A Long Road (100% completion) |
| Silver | Cunning Stunts (250 stunts; Gameleap: of 397); The Shootist (gold in all shooting range challenges; Gameleap: 42); Strangers & Freaks (8 stranger strands); Don't Touch My Deck (3 card sets); You WAiNKer! (WAiNK scans at 100 locations); Maximum Withdrawal (rob and escape 5 bank vaults; Gameleap: of 8) |
| Bronze: story | Just Like Paradise (Gone Fishing); Paradise Lost (Ch1); T**s Ass Drug Money (Ch2); Vice City, Baby! (Ch3); Top Of The World, Ma (Ch4); Trust (Breakfast Run); Break the Bank (The Cartel Heist); Family Matters (Child's Play); DWNFALL (Headliners); Hi-Jacked (VCIA Takedown); Snow Storm (Operation Savage Glory) |
| Bronze: activities | Master of None (try every activity type; Gameleap: 9); Top Fun (win a drone race at every location; Gameleap: 14); Earn Cash, Not Kudos (win 20 different races); Baited My Tackle (beat Cal's fishing challenge); Stick Fiddler (finish an arcade game); Positive Mental Attitude (meditate at every spot; Gameleap: 18); One Last Thing (50 challenges; Gameleap: of 80); Whip It Good (discover/scan 100 vehicles); The Goodtime State (reveal the whole map) |
| Bronze: strangers | Road to Rehabilitation (Andy's final mission; Gameleap: Lucia only); This Was No Boat Accident (Kenton's final mission; Gameleap: 7 shipwrecks); The Lone Rider (Billy's final mission); Supply & Demand (Randy's final mission; Gameleap: deliver the 16 listed cars); Spin On This! (Tyrone's final mission; Gameleap: Jason only); Fair Game (Bret's unique animal hunt) |
| Bronze: crime/money | Hot Together (lose a 4-star wanted level with your partner); Retail Therapy (rob 3 shops in a row with your partner); Gunslinger (5 takedowns in one Combat Focus); Catch Me If You Can (unscheduled departure at VCIA, i.e. steal a jet); Challenging Tank (steal a military tank / Rhino); Sneakthief (rob a jewelry store undetected); A Classic Blitz Play (rob an armored truck and escape); Pest Control (one operation per gang, 9 gangs); Dime on the Dollar (launder $250,000 in marked bills); Treat Yo Self (spend $100,000 in shops); Little Boxes (buy all 8 garages); On the Spot (register 10 vehicles with Scooter Bros) |
| Bronze: secret one-offs | In The Beginning… (cocktail / Apple Martini at Ocean Beach rooftop bar); Capital Offense (drive through a showroom window); Let's Go Bowling (steal the 3 key valuables at Kingpin Bowling: PowerPyx and Gameleap agree; OfZen says "bowl at the Kolt alley", which conflicts); Personal Best (max Strength on both characters); Actions Speak Louder (500 criminal-profile actions); Bad Luck, I Guess (PowerPyx: rob the same Payday Loans again on foot; Gameleap: unknown, so **single_source**); The Truth Is Out There (UFO easter egg); Ten Pin (kick 10 pedestrians off a bike within 60 s; OfZen's wording differs) |

**Confidence**
- Names and grades: **cross_checked** (the 1/2/6/46 split and the Silver/Platinum names were re-verified against meowdb and ggrecon (citing GTABase); the second Gold, "You Gotta Know When to Get Off", is confirmed by meowdb only, ggrecon names only "A Long Road"). The one censored name ("T**s Ass Drug Money") cannot be checked in raw form.
- Main and side descriptions: **cross_checked**.
- Secret one-off triggers and the Gameleap/OfZenAndComputing details (descriptions, thresholds, "Let's Go Bowling" and "Bad Luck, I Guess" triggers): **single_source** to **community_report**; **unverified** (not re-checked by the supervisor).

**Sources**: https://powerpyx.com/gta-6-grand-theft-auto-vi-trophy-guide-roadmap · https://www.gameleap.com/articles/gta-6-trophies-achievements-list · https://www.ofzenandcomputing.com/gta-6-trophy-list-trophies-achievements/ · https://meowdb.com/gta6/trophies · https://www.ggrecon.com/articles/gta-6-trophies-achievements-list-platinum/

---

## 2. Stick Ups (game counts 91; seed and package have 87; 50 required)

**Findings**
- The total of 91 and the requirement of 50 are corroborated by FinalBoss ("50 of 91" progress line), which is effectively the only web source, plus the seed video (video.1906). **cross_checked** (1 web source + video).
- No public source lists all 91. allthings.how lists 33 and meowdb lists 45 (a partial, crowd-sourced list). Neither is complete.
- Four store names appear in these sources that are **not** in `04_stickups_87.md` or the seed. They are **4 candidates** that would make 91. **91 is inferred (87 + 4); no source lists all 91**, so these 4 are not proven to be the missing 4:

| Candidate | Area | Sources | Confidence |
|---|---|---|---|
| Hank's Waffles | Port Gellhorn (region from allthings.how only; meowdb lists it without a region) | allthings.how stick-up map; meowdb stick-ups (2 list sources). metaforge (listed with Rob/Hostage options) is **unverified** (not re-checked) | cross_checked |
| Righto Cash & Carry | Boone Speedway (region from allthings.how only; meowdb lists it without a region) | allthings.how; meowdb | cross_checked |
| Marbles - Key Lento | Key Lento | allthings.how; meowdb (use a hyphen to match the seed style; allthings.how uses an en dash) | cross_checked |
| Frank's Waffles | **disputed**: Tequesta (allthings.how) vs Vice-Dale County (gtaboss) | allthings.how only. **Not on meowdb.** gtaboss files it under "Cafes & Takeout" in Vice-Dale County and does not say it is robbable. libertycity.net (fast food, Tequesta, not said to be robbable) is **unverified**. **Unproven as a stick-up** | single_source (unconfirmed) |

- The seed already uses "Frank's Waffles (Tequesta)" in `secret.the-final-flush`, which is another unconfirmed Tequesta claim.
- Caveat: the counts work out (87 + 4 = 91), but this is arithmetic inference only. No source shows the full in-game 91-item list. Waffle restaurants may be counted as "fast-food counters" (FinalBoss says eligible sites include "convenience stores, liquor stores and fast-food counters"), which fits.
- Side note: meowdb shows region names finer than ours (e.g. Xero Food Mart - Belville under "Belville", where the package says "Waning Sands"). These are regions as presented by the source. Not verified.

**Sources**: https://allthings.how/gta-6/map/stick-up/ · https://meowdb.com/gta6/stick-ups · https://metaforge.app/gta-6/gta-6-stick-ups-how-to-rob-stores · https://finalboss.io/gta-6-smash-n-grab-locations · https://libertycity.net/map/gta6/836-franks-waffles.html (unverified) · https://www.gtaboss.gg/gta-6/map/food-frank-s-waffles

Note: https://gta.wiki/w/Hanks_Waffles was removed as support for "Stick Up". It confirms only that the diner exists in Port Gellhorn and is robbed in a trailer clip; it does not call it a Stick Up.

---

## 3. Other completion counts

### Smash 'n' Grabs: 35 total, 34 required
- **cross_checked** (gta.wiki, FinalBoss). The 35 names match the seed's 35 `subtype == 'smash'` objectives, with one exception:
  - Seed has **"Ayoka Jewelers"**. gta.wiki and FinalBoss spell it **"Akoya Jewelers"**. OpenClip (a footage library) uses "Ayoka Jewelers". This is a conflict, and the in-game spelling is **unverified**. The majority of guide sources use "Akoya". Check against a game screenshot before changing it.
  - Minor diacritics/case differences, which are not errors: seed "Joyeria Empeños" vs gta.wiki "Joyeria Empenos"; "ICEGEM" vs "Icegem"; "Casa de Empeno" vs "Casa De Empeno".
- Sources: https://gta.wiki/w/Smash_'N'_Grabs · https://finalboss.io/gta-6-smash-n-grab-locations

### Bank Jobs: 14 small + 8 big = 22, all 22 required
- **cross_checked** (FinalBoss plus the seed video). Payday Loans (7) are counted separately.
- The small-bank names match the seed's 14 (FinalBoss and PowerPyx small-bank lists look consistent; not checked name by name by the supervisor, so **unverified** in detail).
- Big vaults per FinalBoss: Fleeca VCIA, Fleeca Tequesta, Lombank Downtown, Fleeca Downtown, and in Ocean Beach **two Lombank vaults**, one Fleeca and one ShoreFront. These match the seed's 8.
- **Two Lombank big-bank vaults in Ocean Beach: cross_checked (2 sources: FinalBoss and PowerPyx).** FinalBoss says "the two Ocean Beach Lombanks are separate jobs". PowerPyx lists big vaults #19 and #21 as both Lombank, Ocean Beach, with different payouts ($135k-$205k and $75k-$135k), which can be used to tell them apart. The seed row `rob.bigbank.lombank-ocean-beach-2` should therefore **not** be flagged `is_duplicate_of` the first row.
- **A third Lombank (a small bank, #10) is also in Ocean Beach** and shares the `name_en` "Lombank - Ocean Beach" with the two vaults but has subtype `bank`. Seed rows must be distinguished by subtype and id, not by name.
- Maximum Withdrawal trophy = 5 of the 8 vaults.
- Sources: https://finalboss.io/gta-6-bank-jobs-vaults · https://powerpyx.com/gta-6-all-bank-jobs-locations-bank-vaults

### Gang Operations: 39 across 9 gangs plus "Other Criminals"
- **cross_checked** (FinalBoss plus the seed video) for the total of 39 and the seed names. The per-gang breakdown below is **unverified** (not re-checked by the supervisor).
- FinalBoss's "Sound4Sond Studio" is a source typo; the seed's "Sound4Sound Studio" is correct per its other spellings.
- Breakdown (FinalBoss):
  - Kingfishers 3 (Fishing Shacks, Manatee Motel, Sunrise RV Park)
  - Kolts & Associates 5 (Brooks Boatworks, June Warehouse, Kingpin Bowling, La Cascara Motel, Stash House)
  - M7 2 (M7 Compound, Weed Grow)
  - La Polilla Negra 2 (Palmer Fishing Warehouse, Watson Bay Safehouse)
  - Final Chapter 4 (Biker Hideout, Farm Fix Meth Lab, Hog Stars Garage, Irons Building Supply)
  - San4San 5 (Illegal Sneaker Trade, JanJak's Garage, La Perle Trap House, Parlor Apartments, Sound4Sound Studio)
  - PTT Youngin$ 2 (Kamar Devon Community Center, Southside Trap House)
  - The Guardia Brothers 3 (Casa Guardia, Saber Shipping Facility, Saber Shipping Yard)
  - Other Criminals 13 (Backroom Weed Front, Carter Mining Boathouse, Chatfield Storage & Logistics, Cigar Import Front, Exotic Animals Front, Gas Station Meth Front, Industrial Weed Grow, Leonida Carrier Warehouse, Mill Station Radar Base, Ocean Beach Lab, Slator Towing Inc, Vespucci Mansion, Walker Farm)
- "Illegal Goods Store" (Ultimate Edition only) is **not** part of the 39.
- The seed's gang_operation objectives have no gang field and no region.
- Source: https://finalboss.io/gta-6-gang-operations

### Collectible cards: 480 cards, 18 sets, 15 sets required for 100%
- **cross_checked** (thedroidguy, gta.wiki; gtaboss map filter also shows "Collectible Cards 480"). This matches the video's 0/15.
- Cards per set (thedroidguy):
  - Vice City Flamingos 24, Vice City Narcos 24, Vice City Manatees 24, Vice City Club De Fútbol 30
  - Liberty City Swingers 24, Liberty City Penetrators 24, Liberty City Wrath 24
  - Los Santos Corkers 24, Los Santos Panic 24, Los Santos Pounders 24
  - Backyard Wrestling 12, America's Next Top Hooker 24, Delights Dancers 18
  - Jack of Hearts Dancers 36, Nine1Nine Dancers 36, The Legends of Ratface 36, Right Wing: America's Hero 36, Ed Comics Universe 36
  - The sum is 480. The minimum to finish 15 sets is 372 cards (the 15 smallest sets).
  - gta.wiki says sets hold "18 to 36", which slightly conflicts with Backyard Wrestling = 12. The per-set counts are therefore **single_source**.
- The 14 package/seed set names match. The seed's "Right Wing" should be "Right Wing: America's Hero".
- The package's "~484 locations" does not match 480 cards; 480 is **cross_checked**.
- The seed has only 50 individual `card` objectives, out of 480.
- Sources: https://thedroidguy.com/gta-6-collectible-cards-1295205 · https://gta.wiki/w/Collectible_Card_Sets · https://www.gtaboss.gg/gta-6/map

---

## 4. PSN trophy sync feasibility

**Findings**
- **There is no public, official Sony API or OAuth program that lets third parties read a user's trophies.** No developer portal or documentation turned up in searches. Every known integration uses reverse-engineered mobile-app endpoints. Confidence: **cross_checked as absence** (it cannot be proven). PSNAWP describes itself as an "unofficial and reverse-engineered API wrapper". The PlayStation-Stars page does **not** call the API unofficial; it says only that it is not affiliated with Sony.
- **`psn-api` (npm, achievements-app/psn-api)**: README read on unpkg at v2.18.0. Maintenance status is **unverified**: the README gives no date and no release date was found.
  - Auth flow:
    1. The user logs in to playstation.com in a browser and copies the `npsso` value from `https://ca.account.sony.com/api/v1/ssocookie`.
    2. `exchangeNpssoForAccessCode(npsso)` returns an access code.
    3. `exchangeAccessCodeForAuthTokens(code)` returns access and refresh tokens.
    4. `exchangeRefreshTokenForAuthTokens()` renews them.
    - Older docs used the names `exchangeNpssoForCode` / `exchangeCodeForAccessToken`.
  - Trophy calls: `getUserTitles`, `getTitleTrophies`, `getUserTrophiesEarnedForTitle`, `getTitleTrophyGroups`, `getUserTrophyGroupEarningsForTitle`, `getUserTrophyProfileSummary`.
  - README warnings: the NPSSO "is equivalent to your password", do not expose it; "not intended to be used for spam or abuse." It gives **no statement about Sony affiliation, ToS or rate limits.**
  - Reading other users' trophies depends on their privacy settings.
- **Token lifetimes**:
  - Access token about **60 minutes** (PlayStation-Stars docs; **single_source**).
  - Refresh token about **2 months**, after which a new NPSSO is required (PSNAWP docs; **single_source**).
  - NPSSO cookie lifetime itself: **unverified**. Generating a new npsso on the same account expires the previous one (PSNAWP); signing out of all devices can invalidate it (PlayStation-Stars).
- **Sony ToS** (PlayStation Terms of Service, "Last revised: April 2026"):
  - §10.7 bans "automated methods, such as bots or scripts to interact with Content".
  - §10.3 bans reverse engineering.
  - §10.6 bans circumventing "authentication mechanism[s]".
  - §3.3 requires users to safeguard sign-in/authenticating information.
  - Section numbers and quoted text confirmed against both ToS URLs. §10.7 is scoped to "Content" ("automated methods, such as bots or scripts to interact with Content"), so applying it to trophy reading is **interpretation**. There is no explicit clause on third-party trophy readers. **official** (text) / applicability interpretation, **unverified**.
- **Ban risk**: PSNAWP states "Excessive use of API may lead to your PSN account being temporarily or permanently banned" and self-limits to 300 requests per 15 minutes. **single_source** (library author).

**Risks, precisely**
1. **Credential risk**: an NPSSO is a full-session credential. If our backend stores it, it is a password-equivalent secret for the user's PSN account (PlayStation-Stars lists what it can reach: trophies, PlayStation Stars membership, purchase and entitlement history, and possibly personal data such as real name and date of birth). It needs encryption at rest, and it is a liability if leaked.
2. **ToS/account risk**: automated access to undocumented endpoints likely breaches §10.6/§10.7. Enforcement falls on the user's account (temporary or permanent ban possible), not on us.
3. **Fragility**: endpoints and the OAuth client can change without notice. There is no SLA.
4. **UX**: users must manually copy a cookie value roughly every 2 months.
5. **Rate limits**: unpublished. Stay at or below PSNAWP's self-imposed 300 requests per 15 minutes.

**Recommendation**: if built at all, make it opt-in and local-first. Process the token on the user's device or keep it in the session only, never stored server-side. Read only the user's own trophies for the single GTA VI title. Show a clear warning. Manual tick-off stays the primary path.

**Sources**: https://npmjs.com/package/psn-api · https://unpkg.com/psn-api@2.18.0/README.md · https://pypi.org/pypi/PSNAWP · https://andshrew.github.io/PlayStation-Stars/query-api · https://www.playstation.com/terms

---

## 5. Interactive maps

Header inspection is not possible here: WebFetch does not expose X-Frame-Options or CSP, so frame-ability is **unverified** and left to the Playwright test.

| Site | What it offers | Coordinates | Mobile | Embed/reuse terms | API | Confidence |
|---|---|---|---|---|---|---|
| **gta6.city/embed/map** | The fetch returned only head metadata: "interactive map of Leonida… search every location… share any spot via a link". Marked `noindex` (consistent with an embed route). | unknown (meta field "map-coordinates" = 0) | unknown | No terms visible | none found | unverified (not re-checked) |
| **gtamap.io** | About 100 layers (collectibles 3,560, missions 1,594, vehicles 7,661, loot boxes 921, boats 2,269, …), transit, districts, shareable pin URLs, JSON/GeoJSON export/import of user data. mcpservers.org cites about 6,839 locations and 347 interiors. | GTADB.ORG meter grid; game coordinates credited to GTAVIMap | probably (touch tips) | Unofficial fan site. **CC BY 4.0 covers only three named assets**: GTADB.ORG tiles, GTADB.ORG landmarks, and Open GTA 6 Map data (fbritoferreira). GTAVIMap coordinates/vehicles (jeanropke): **no license stated**. LeonidaPedia imagery: "World and artwork (c) Rockstar Games". **No embed terms published**; embedding gtamap.io is undocumented. Reuse of any CC BY asset requires attribution. The /disclaimer/ page was not read. | none documented (a third-party directory lists an "MCP server"; its provenance is unverified) | single_source |
| **gtabase.com/gta-6/map** | The fetch returned an article, not the map widget. The search shows a `?feature=<slug>` URL param (atm, safe-179, easter-egg, street-food, mural, airport…). Deep-link fetch failed. | unknown | unknown | No terms visible | none found | unverified (not re-checked) |
| **thegta6map.com** | 2,563 pins in 24 layers (landmarks, safehouses, banks, gun stores, convenience stores, fences, racing, easter eggs, …) | not mentioned | "works on phone" | Unofficial. Rights holders can request removal. Terms page exists but was not read. Map image © Rockstar. | none | single_source (not re-checked) |
| **vice-map.com** | Categories: Locations, Missions, Collectibles, Activities, Shops & Services, Vehicles. RSS feed, Chrome extension. | `at=x,y` param | responsive tag only | **Official embed docs at https://vice-map.com/embed**: iframe `https://vice-map.com/embed/map`, params `?marker=<name>` and `?at=<x>,<y>`. "Free to embed on any site". Must keep the credit line under the map. No cookies. Unofficial fan site. | none (RSS only) | single_source (site's own statement; confirmed by supervisor, no license text, frame-ability untested) |
| **gtaboss.gg/gta-6/map** | 5,573 markers: Robberies 582, Activities 373, Exploration 1,287, Vehicles 819, Ammu-Nation 24, Style 121, Food & Drink 397, Pickups 1,177, …; sidebar includes **Collectible Cards 480**. Per-marker pages exist (e.g. /gta-6/map/food-frank-s-waffles). | "Show coordinates" toggle | responsive tag only | No terms or embed docs found | none | single_source (not re-checked apart from the Frank's Waffles page) |

**Takeaway**: vice-map.com is the only site with documented, explicitly permitted embedding. gtamap.io's CC BY 4.0 applies only to the three named assets above (not to the site), the rest is unlicensed or Rockstar-credited, and the site publishes no embed terms. All others: treat as "link out", not "embed", unless the Playwright test and the site's terms say otherwise.

**Sources**: https://gta6.city/embed/map · https://gtamap.io · https://mcpservers.org/servers/gtamap-io · https://www.gtabase.com/gta-6/map · https://thegta6map.com · https://vice-map.com · https://vice-map.com/embed · https://www.gtaboss.gg/gta-6/map

---

## Proposed seed corrections (not applied: seed not edited)

1. **Trophies (55)**: add the grade to every trophy objective. Platinum: Vice Got a Price!. Gold: You Gotta Know When to Get Off, A Long Road. Silver: Cunning Stunts, The Shootist, Strangers & Freaks, Don't Touch My Deck, You WAiNKer!, Maximum Withdrawal. All other 46 are Bronze. Names: no changes needed. Optionally add the paraphrased descriptions from §1. Mark "Bad Luck, I Guess" and the "Let's Go Bowling" triggers as single_source / unverified.
2. **Stick Ups**: add 4 objectives and set `cat.stick_ups` known names to 91:
   - Hank's Waffles (Port Gellhorn), cross_checked
   - Righto Cash & Carry (Boone Speedway), cross_checked
   - Marbles - Key Lento (Key Lento), cross_checked
   - Frank's Waffles: **not a confirmed stick-up**. Add only as `single_source` / unconfirmed, or hold back; region disputed (Tequesta vs Vice-Dale County).
   - 91 is inferred (87 + 4); no source lists all 91.
3. **Smash 'n' Grabs**: flag "Ayoka Jewelers" with a conflict note. Guides (gta.wiki, FinalBoss) spell it "Akoya Jewelers". Verify in-game before renaming.
4. **Big Bank Jobs**: the two "Lombank - Ocean Beach" vault entries are both real (cross_checked, FinalBoss and PowerPyx). Un-flag `rob.bigbank.lombank-ocean-beach-2` as a duplicate, give distinct ids/labels (e.g. "Lombank - Ocean Beach (1)/(2)", payout ranges as differentiator) and note the third Lombank (small bank) in Ocean Beach.
5. **Card sets**: rename "Right Wing" to **"Right Wing: America's Hero"**. Add the card count per set (§3, single_source).
6. **`cat.collectible_cards`**: set total_known = **480**, replacing the package's "~484". The seed has only 50 of 480 card objectives, so card-level tracking is incomplete.
7. **`cat.card_sets`**: required 15 / total 18 is now cross_checked by web sources (thedroidguy, gta.wiki) as well as the video. Raise confidence beyond the video, if a per-source field exists.
8. **Gang operations**: add a gang field per §3 (9 named gangs plus "Other Criminals" = 39; breakdown unverified). Note that "Illegal Goods Store" (Ultimate Edition) is excluded.
9. **Bank Jobs / Smash / Gang Ops totals**: 22 (14+8), 35/34 and 39 are all cross_checked; no change.

---

## 6. PSN risk text for users (Arabic, shown before enabling sync)

This text is consistent with the SPEC.md section 3 amendment (2026-12-15 (2)). Sync is optional, off by default, and requires a recorded acknowledgement (`user_settings.psn_risk_acknowledged_at`).

1. رمز npsso يعادل جلسة دخول كاملة إلى حساب PlayStation لمدة تصل إلى شهرين تقريباً. من يحصل عليه يستطيع الوصول إلى حسابك (بيانات الحساب، وسجل المشتريات، وربما بيانات شخصية مثل الاسم الحقيقي وتاريخ الميلاد). لا تشاركه مع أي أحد.
2. هذه الطريقة غير رسمية وغير موثقة من Sony، ولا يوجد برنامج رسمي يتيح لتطبيق خارجي قراءة الكؤوس. قد تخالف شروط خدمة PlayStation (البنود 10.3 و10.6 و10.7)، وقد تحذّر المكتبات المستخدمة من أن الاستخدام المفرط قد يؤدي إلى إيقاف الحساب مؤقتاً أو نهائياً. خطر الإيقاف منخفض لكنه غير معدوم، والمسؤولية تقع على حسابك أنت.
3. قد تتوقف المزامنة في أي وقت إذا غيّرت Sony واجهاتها، وستحتاج إلى نسخ رمز npsso جديد تقريباً كل شهرين.
4. يُخزَّن الرمز مشفراً في الخادم فقط، ولا يصل إلى الواجهة، ويُحذف فوراً عند إلغاء الربط. المزامنة تقرأ الكؤوس فقط ولا تقرأ أي تقدم داخل اللعبة. لا نطلب كلمة مرور PlayStation ولا نخزنها.
5. البديل الآمن: لا تفعّل المزامنة، وحدّث عداد الكؤوس يدوياً. التطبيق يعمل كاملاً بدونها.

**Basis for the text (English notes, not for display)**
- Point 1: PSN-API README ("equivalent to your password"); the PlayStation-Stars page lists what the token reaches (trophies, PlayStation Stars membership, purchase and entitlement history, possibly real name and date of birth). The refresh token lasts about 2 months (PSNAWP, single_source). The npsso lifetime itself is unverified.
- Point 2: Sony ToS (PlayStation Terms of Service, last revised April 2026, confirmed): §3.3 (safeguard sign-in information), §10.3 (reverse engineering), §10.6 (circumventing authentication mechanisms), §10.7 (bots or scripts "to interact with Content"). **§10.7 is scoped to "Content", so applying it to trophy reading is interpretation**, as is the applicability of §10.3 and §10.6. The ban warning is PSNAWP's ("Excessive use of API may lead to your PSN account being temporarily or permanently banned"), single_source.
- Point 3: endpoints are undocumented; no SLA.
- Point 4 follows SPEC.md section 3. Note: the research recommendation in section 4 (local-first, never stored server-side) is stricter than SPEC.md's encrypted server-side storage; the lead should decide which applies, and this text must be changed to match if the stricter option is chosen.
- Point 5: SPEC.md section 3.
