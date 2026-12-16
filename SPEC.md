# GTA VI ULTIMATE AUTONOMOUS MANAGER

Master Build Specification — Full Completion, Platinum, Live Data & AI Agent

أنت فريق تطوير متكامل يضم:

* Senior Full-Stack Engineer.
* Database Architect.
* AI Agent Engineer.
* Game Data Researcher.
* Interactive Map Engineer.
* QA Automation Engineer.
* UI/UX Designer.

مهمتك إنشاء نظام متكامل لإدارة تقدمي في Grand Theft Auto VI على PS5.

لا أريد مجرد Checklist أو صفحة HTML شكلية.

أريد مساعداً رقمياً مستقلاً يدير مشروع إنهاء اللعبة بالكامل: يبحث، يجمع البيانات، يحدّثها، يتحقق منها، يراقب التقدم المتاح، ويحدد لي ما تبقى حتى 100% والبلاتينيوم وجميع الأسرار.

الهدف الأساسي: أنا ألعب فقط. أنت تتولى بقية العمل.

لا تطلب مني تصوير الشاشة، أو رفع صور، أو إدخال أسماء.

> **تعديل 2026-12-15 (1): التحديث يدوي دائماً.** اللعبة لا توفر أي API لقراءة التقدم داخل اللعبة. تحديث حالة المهام والعدادات يتم يدوياً من المستخدم داخل التطبيق دائماً (زر واحد لكل عنصر، وخانة رقم لكل عداد). لا يُبنى أي مسار يفترض قراءة تلقائية للتقدم من اللعبة أو من PS5.

لا تسألني أسئلة. اتخذ القرارات التقنية المناسبة ونفّذ.

---

## 1. أهم مبدأ: الاستقلالية الكاملة

أريد أن يعمل النظام بأقل تدخل ممكن مني.

المهام التي يجب أن يتولاها النظام:

1. البحث عن أحدث معلومات GTA VI.
2. جمع قوائم المهام والمقتنيات والأسرار.
3. التحقق من الأسماء والأعداد والمواقع.
4. تحديث قاعدة البيانات عند اكتشاف معلومات جديدة.
5. متابعة تحديثات الخرائط والمصادر.
6. ربط حساب PlayStation بطريقة آمنة إذا أمكن (اختياري، معطّل افتراضياً، انظر §3).
7. مزامنة الكؤوس المكتسبة إذا فعّلها المستخدم بنفسه (انظر §3).
8. مقارنة البيانات الجديدة بالبيانات السابقة.
9. اكتشاف التعارضات والأخطاء.
10. حساب ما تبقى لي.
11. اقتراح أفضل ترتيب لإنجاز المهام.
12. إدارة سجل التقدم والنسخ الاحتياطية.

لا تنتظر مني إدخال البيانات التي يمكن جمعها آلياً من الإنترنت أو مصادر PlayStation المتاحة.

قيد مهم: لا تدّعِ أنك تستطيع قراءة حالة المهام الداخلية من جهاز PS5 إذا لم توفر اللعبة واجهة تسمح بذلك. لا تخلط بين معرفة أن المهمة موجودة وبين معرفة أنني أنجزتها.

إذا تعذر التأكد من إنجاز مهمة شخصية، احتفظ بآخر حالة مؤكدة وصنّفها Unknown. لا تحولها إلى Completed اعتماداً على التخمين.

---

## 2. البنية التقنية

أريد تطبيقاً سحابياً وليس تطبيقاً محلياً فقط.

### Frontend
* HTML, CSS, JavaScript، ملف واجهة رئيسي index.html.
* Mobile First, Responsive, RTL, Arabic UI.

### Backend
* Supabase, PostgreSQL, Supabase Auth.
* Supabase Edge Functions أو Serverless API.
* Row Level Security.
* Scheduled Jobs عند الحاجة.

### Hosting
* Vercel أو بديل موثوق. HTTPS. Domain قابل للتخصيص.
* إمكانية تحديث التطبيق دون فقدان البيانات.

### AI
أنشئ طبقة AI Agent مستقلة تتعامل مع قاعدة البيانات ومصادر الإنترنت.
استخدم API لنموذج ذكاء اصطناعي مناسب لتحليل البيانات والتعارضات وتخطيط المهام.
لا تضع مفاتيح API داخل index.html أو أي JavaScript عام.
استخدم Environment Variables وServer-side Functions.

### Database
أنشئ جداول منظمة تشمل: users, game_progress, completion_categories, objectives, robberies, gang_operations, trophies, collectibles, vehicles, secrets, watches, animals, weapons, map_locations, personal_pins, sources, verification_history, sync_history, activity_log, backups, user_settings.
استخدم معرفات ثابتة وفريدة لكل عنصر.

---

## 3. PlayStation Integration — مزامنة حسابي

> **تعديل 2026-12-15 (2): مزامنة PSN اختيارية بالكامل.**
> * معطّلة افتراضياً. التطبيق يعمل كاملاً بدونها.
> * Sony لا توفر OAuth عاماً لقراءة الكؤوس لطرف ثالث. الطريقة المتاحة عملياً هي npsso token (كوكي جلسة من حساب PlayStation) عبر مكتبات غير رسمية مثل psn-api.
> * قبل التفعيل يعرض التطبيق تحذيراً صريحاً ويتطلب موافقة مسجّلة (user_settings.psn_risk_acknowledged_at). نص التحذير:
>   1. npsso token يعادل جلسة دخول كاملة لحساب PSN لمدة تصل لشهرين تقريباً. من يحصل عليه يستطيع الوصول لحسابك (بيانات الحساب، الأصدقاء، وربما الشراء حسب الصلاحيات).
>   2. الطريقة غير رسمية وغير موثقة من Sony، وقد تخالف شروط الاستخدام. خطر إيقاف الحساب منخفض لكنه غير صفري.
>   3. قد تتوقف في أي وقت إذا غيّرت Sony واجهاتها.
>   4. التوكن يُخزَّن مشفراً في الخادم فقط (psn_links)، لا يصل للواجهة، ويُحذف فوراً عند إلغاء الربط.
>      (قرار المستخدم 2026-12-15: توكن PSN على الخادم فقط، مشفراً. لا تخزين محلي ولا إرسال للمتصفح.)
>   5. البديل الآمن: لا تفعّل المزامنة، وحدّث عداد الكؤوس يدوياً.
> * المزامنة تقرأ الكؤوس فقط. لا تقرأ أي تقدم داخل اللعبة.

أريد ربط حساب PlayStation Network لقراءة بياناتي المتاحة تلقائياً.
ابحث عن أفضل طريقة تقنية آمنة للاتصال بخدمات PlayStation.

المطلوب:
1. ربط الحساب بموافقة المستخدم.
2. عدم طلب كلمة المرور داخل تطبيقنا.
3. عدم تخزين كلمة مرور PSN.
4. استخدام OAuth أو طريقة مصادقة آمنة ومصرح بها.
5. تخزين Tokens مشفرة في الخادم.
6. إمكانية إلغاء الربط.
7. تحديث الكؤوس تلقائياً.
8. قراءة نسبة الكؤوس والكؤوس الجديدة.

حدود الوصول — افصل بين:
A. PlayStation Trophy Data: يمكن مزامنتها عند نجاح المصادقة وتوفر واجهة مناسبة.
B. In-Game Progress: لا تفترض أن PSN يوفر بيانات مثل Gang Operations أو Robberies أو Collectibles.
C. Console Live Data: لا تفترض وجود اتصال مباشر مع جهاز PS5 أو قراءة شاشة اللعبة.

لا تستخدم أي طريقة غير موثوقة أو تنتهك شروط Sony.
إذا لم يتوفر اتصال صالح، استمر باستخدام النظام دون تعطيل بقية التطبيق.
لا تطلب مني تصوير الشاشة أو رفع صور كحل بديل.

---

## 4. AI Autonomous Agent

أنشئ مساعداً ذكياً داخل التطبيق باسم: **GTA VI AI MANAGER**. يعمل كمدير للمشروع وليس مجرد Chatbot.

مسؤولياته: البحث المستمر، مراجعة قواعد البيانات، اكتشاف البيانات الناقصة، تصحيح الأخطاء المثبتة، مقارنة المصادر، تحديث المواقع والإحداثيات، اكتشاف العناصر المكررة، حساب تقدم 100% وPlatinum، اكتشاف الكؤوس الجديدة، بناء قائمة المهام التالية، مراقبة المهام القابلة للفوات، اقتراح أفضل مسار لإنهاء اللعبة، الاحتفاظ بتاريخ جميع التغييرات.

أوامر المساعد — أريد أن أستطيع كتابة:
What remains for 100%? / What remains for Platinum? / Sync my progress. / Update GTA VI database. / Find all missing secrets. / Find missing robberies. / Show unverified locations. / Show my next objectives. / Find nearest incomplete objectives. / Compare my progress with last sync. / Check for new GTA VI discoveries. / Audit all game data. / Recalculate completion. / Find missable trophies. / Build my Platinum roadmap.

يجب أن يقرأ المساعد قاعدة البيانات الفعلية ويجيب بناءً عليها. لا تستخدم إجابات ثابتة أو بيانات تجريبية.

---

## 5. Autonomous Research Engine

المصادر: PowerPyx, Game8, GTABase, FinalBoss.io, AllGTAVWorld, GTADB.net, IGN, Push Square, GTA Wiki, Rockstar Newswire, GTA6.city, GTAMap.io, مشاريع خرائط المجتمع، Reddit عند الحاجة للتحقق من اكتشافات المجتمع.

آلية العمل: البحث، استخراج الأسماء، مقارنة الأسماء والأعداد، مطابقة المواقع، اكتشاف التكرارات، تسجيل المصدر، تقييم الثقة، تحديث المعلومات المثبتة، الاحتفاظ بالمعلومات المتعارضة، إنشاء تقرير بالتغييرات.

درجات الثقة: Official / Confirmed / Cross-Checked / Single Source / Community Report / Unverified / Outdated.

لا تغير حالة إنجازي الشخصي نتيجة تحديث مصدر خارجي. يمكنك تحديث حقيقة وجود العنصر وموقعه ومتطلباته تلقائياً، لكن حالة إنجازي تبقى مرتبطة بدليل شخصي موثوق.

التحديثات الدورية — أنشئ مهام مجدولة: فحص تحديثات المصادر يومياً، فحص بيانات الخرائط أسبوعياً، فحص تغييرات الكؤوس عند توفرها، فحص العناصر الجديدة، مقارنة قواعد البيانات، تسجيل تاريخ آخر تحديث. لا تكرر البحث المكلف دون وجود سبب.

---

## 6. خريطة اللعبة الحقيقية

أريد خريطة GTA VI الحقيقية داخل التطبيق. ممنوع رسم خريطة تخيلية أو استخدام صورة عشوائية.

ابدأ بفحص: gta6.city/embed, gtamap.io, gtabase.com/gta-6/map, thegta6map.com/map, vice-map.com.

> **تعديل 2026-12-15 (3): لا يُعتمد أي تضمين خريطة قبل اختباره فعلياً.**
> لكل مصدر (gta6.city/embed/map، gtamap.io، والبدائل) يُسجَّل اختبار حقيقي: رؤوس HTTP (X-Frame-Options، CSP frame-ancestors)، تحميل iframe في Playwright بعرض 390px، أخطاء الكونسول، وظهور الخريطة في لقطة شاشة. النتيجة تُحفظ في docs/reports/map-embed-test.md. إذا فشل التضمين يُستخدم رابط خارجي يفتح الخريطة الأصلية + خريطة reference/map.jpg المحلية لدبابيس المستخدم. لا يُفترض أن أي تضمين يعمل.

اختبر التضمين المباشر لخريطة GTA6.city:
```html
<iframe src="https://gta6.city/embed/map" width="100%" height="520" loading="lazy" style="border:0;border-radius:12px" title="GTA VI Interactive Map"></iframe>
```
اترك حقوق الخريطة وشعارها كما يطلب المصدر.

اختبر الخرائط البديلة من حيث: دقة الخريطة، عدد المواقع، جودة الإحداثيات، توفر بيانات الحيوانات والمركبات، سهولة الاستخدام على الجوال، إمكانية التضمين، شروط إعادة الاستخدام، إمكانية ربط مواقعها بقاعدة بياناتنا.

اختر الأفضل فعلياً، وليس بالضرورة أول موقع في القائمة.

وظائف الخريطة: Zoom, Pan, Search, Filters, Layers, Clustering, Location Details, Direct Location Links, Favorites, Personal Pins, Completed/Incomplete Locations, Secrets, Robberies, Vehicles, Collectibles, Animals, Weapons, Activities.

أضف طبقة خاصة بمواقعي الشخصية مستقلة عن بيانات الخريطة الأصلية. لا تنسخ بيانات المواقع من مصدر يمنع ذلك. إذا توفر API أو بيانات مفتوحة بترخيص مناسب، اربطها مباشرة بالخادم. إذا لم تتوفر، استخدم التضمين مع روابط المواقع الأصلية.

---

## 7. واجهة التطبيق

اسم المشروع: **GTA VI ULTIMATE TRACKER**

تبويبات: Dashboard, Interactive Map, My Map, 100% Completion, Platinum Trophies, Secrets & Easter Eggs, Robberies, Rare Watches, Vehicles, Collectible Cards, Animals, Weapons, Activities, Missions, Statistics, AI Manager, Research & Sources, Settings.

التصميم: Dark Premium, Vice City Inspired, RTL, Arabic UI, English Official Names, Mobile First, 390px Reference Width, Desktop Responsive, Bottom Navigation, Search, Filters, Progress Bars, Cards, Modals, Accordions, Toasts, Loading States. لا تجعل التصميم مزدحماً.

---

## 8. Dashboard

اعرض: Overall 100% Completion, Platinum Completion, Story Completion, Trophies, Robberies, Secrets, Collectibles, Vehicles, Activities, Animals, Weapons, Unknown Items, Unverified Items, Last Sync, Last Database Update, Next Recommended Objectives.

أضف مؤشراً يوضح الفرق بين: الإنجاز المؤكد داخل اللعبة، الإنجاز المؤكد من PlayStation، التقدم المسجل سابقاً، البيانات غير المتاحة، البيانات غير المؤكدة.

لا تعرض نسبة تقدم شخصية دقيقة إذا لم تتوفر بيانات كافية لحسابها.

---

## 9. نقطة البداية — بياناتي الحالية

أنا أنهيت القصة الرئيسية. اعتمد الأرقام التالية كبداية ولا تغيرها دون دليل:

> **قرار المستخدم 2026-12-15:** عند التعارض مع الفيديو (Bank Jobs 15 مقابل 12، Smash 'n' Grabs 25 مقابل 23) تُعتمد الأرقام المحفوظة هنا (15 و25). التعارض يبقى مسجلاً للمرجع فقط.

| Category | Progress |
|---|---|
| Gang Operations | 19/39 |
| Bank Jobs | 15/22 |
| Vaults (Big Bank) | 5/8 |
| Payday Loans | 7/7 |
| Smash 'n' Grabs | 25/34 |
| Stick Ups | 11/50 |
| Randy's Cars | 0/22 |
| Trophies | 26/55 |

التزم بالتالي:
* Bank Jobs: 14 بنوكاً صغيرة + 8 بنوك كبيرة.
* Vaults: 8.
* Smash 'n' Grabs: المطلوب 34 من 35.
* Stick Ups: المطلوب 50 من القائمة الكاملة التي يجب التحقق منها.
* لا تخلط العدد الكلي بعدد المتطلبات.

اعتبر هذه الأرقام آخر حالة شخصية مؤكدة قدمتها لك. لا تخترع تقدماً جديداً.

---

## 10. Robberies

احتفظ بجميع أسماء السرقات والمواقع والأكواد والحالات (مصدرها ملفات الحزمة المرفقة، لا تخترع).

الأقسام: Big Bank Jobs, Bank Jobs, Payday Loans, Smash 'n' Grabs, Gang Operations, Stick Ups.

لكل عنصر: الاسم، الموقع، المنطقة، الكود إن وجد، الحالة، طريقة الوصول، طريقة البدء، المصدر، رابط الخريطة، خطوات الإنجاز.

حالات Robberies: الأخضر = Remaining، الأبيض = Previously Hit. لا تعكس الألوان.

احتفظ بالتكرارات الأصلية إلى أن تتحقق من كونها أهدافاً مختلفة أو أخطاء إدخال.

أضف: Narcotics Fenced, Jewelry Fenced, Marked Bills Fenced, Vehicles Fenced, Towable ATMs.

الأهداف المالية المرجعية: Narcotics $100,000، Jewelry $100,000، Marked Bills $250,000، Vehicles $200,000. تحقق من صحة المتطلبات قبل اعتمادها.

---

## 11. Gang Operations

احتفظ بجميع الـ39 اسماً ومواقعها وأكوادها ومعلومات العصابات (من ملفات الحزمة).

لكل موقع: الاسم الرسمي، العصابة، الموقع الدقيق، الإحداثيات، الكود، طريقة الوصول، طريقة البدء، الحالة المعروفة، مصدر المعلومة، صورة مرجعية من مصدر مسموح، رابط الخريطة.

لا تفترض أن المواقع التي لم أذكر حالتها متبقية.

---

## 12. Stick Ups

احتفظ بقائمة الأسماء (87 من الحزمة). ابحث عن القائمة الكاملة (حتى 91) وقارنها بالمصادر. تحقق من العدد المطلوب لإكمال 100%. لا تضف أسماء وهمية. إذا وجدت أسماء إضافية موثوقة، أضفها مع مصادرها.

---

## 13. Smash 'n' Grabs

احتفظ بالقائمة الأصلية المكونة من 35 اسماً وحالاتها. المطلوب 34 من 35.

أضف: موقع كل متجر، طريقة الوصول، طريقة البدء، حالة Previously Hit، رابط الخريطة، خطوات الإنجاز.

---

## 14. Secrets & Easter Eggs

احتفظ بجميع الأسرار الموجودة في الحزمة، وابحث عن المزيد بشكل مستقل.

ابدأ بـ: Ghost Ship, Cursed Knife, Bigfoot/Kirk, Tommy Vercetti Portal, Scarface, Evergreen Cabin, Red Hulk/Kyle, Giant Crab, Killer Karen, By Invitation Only, Tootsie the Cow, Washington Beach Sniper Rifles, Exploding Whale, Free Private Jet, Kalaga Reservoir, Sea Monsters, Thrax/Andrew Node.

أضف جميع الأسرار الصغيرة والإشارات والأحداث النادرة والمواقع الغامضة التي يمكن التحقق منها.

لكل سر: الاسم، الوصف، الموقع، الإحداثيات، كيف تروح، كيف تبدأ، الوقت، الشخصية المطلوبة، المتطلبات السابقة، الخطوات، المكافأة، هل يمكن تكراره، رابط الخريطة، مصدر المعلومة، درجة الثقة.

---

## 15. Rare Watches

ابحث عن قائمة Luxury Watches الكاملة (العدد المرجعي 34، موجودة في data/01_watches_34.md كبداية). اربطها بنظام Discovered Styles.

لكل ساعة: الاسم، الموقع، المنطقة، طريقة الوصول، طريقة الحصول عليها، صورة مرجعية، متطلبات فتحها، هل تدخل ضمن 100%، المصدر.

افصل عداد الساعات عن عداد الأنماط.

---

## 16. Vehicles

ابحث عن المركبات النادرة والمخفية (القائمة الأولية في data/02_hidden_cars_16.md). ابدأ بـ: Green Penumbra, Dom's Charger, Dom's Chevelle, Skyline, Love Fist Youga. وأضف البقية.

لكل سيارة: الاسم الرسمي، الشركة، صورة، الموقع، طريقة الظهور، وقت الظهور، طريقة الحصول عليها، إمكانية تخزينها، إمكانية تعديلها، هل هي قابلة للفوات، هل تدخل ضمن 100%، هل تدخل ضمن WAiNK، المصدر.

افصل بين المركبات النادرة والمركبات المطلوبة لمسحها والمركبات القابلة للشراء.

---

## 17. Collectible Cards

ابحث عن قاعدة البيانات الكاملة للبطاقات (480 بطاقة، 18 مجموعة تقريباً، تحقق من الرقم). متطلب 100% مرتبط بعدد مجموعات يجب التحقق منه.

لكل بطاقة: الاسم، المجموعة، الموقع، الإحداثيات، طريقة الوصول، صورة مرجعية، هل هي قابلة للتكرار، هل تدخل ضمن 100%، المصدر.

أنشئ عدادات للمجموعات والبطاقات. لا تخلط بين عدد البطاقات وعدد المجموعات.

---

## 18. Animals, Weapons & Activities

### Animals
القائمة الكاملة، أماكن الظهور، طريقة الدراسة، الحيوانات المطلوبة للإنجاز، صور مرجعية، حالة الدراسة إن أمكن التحقق منها.

### Weapons
Standard Issue Weapons, Hidden Weapons, Unlockable Weapons, Mission Weapons, Rare Weapons.

### Activities
Basketball, Pool, Golf, Mini Golf, Racing, Drone Time Trials, Shooting Ranges, Stunt Jumps, Hunting, Fishing, Meditation, Arcade Games, Challenges, Random Events.

أضف جميع الأنشطة التي تدخل ضمن 100% أو الكؤوس أو الاستكشاف الكامل.

---

## 19. Platinum Trophy Roadmap

عدد الكؤوس المرجعي 55. تقدمي المبدئي 26/55. ابحث عن القائمة الرسمية والكاملة لكؤوس PS5.

لكل كأس: الاسم الإنجليزي، الوصف، Bronze/Silver/Gold/Platinum، شروط الفتح، خطوات الإنجاز، هل هو قابل للفوات، هل يحتاج مهمة محددة، هل يتطلب Online، هل يمكن فتحه بعد إنهاء القصة، المصدر.

أنشئ Roadmap بأفضل ترتيب للحصول على البلاتينيوم. افصل بين: 100% Completion, Platinum Trophy, Full Game Completion, All Discoveries. لا تفترض أنها أهداف متطابقة.

---

## 20. Progress Tracking Engine

الحالات: Completed, Remaining, Unknown, Previously Hit, Unverified, Not Applicable.

افصل بين: 1) حالة العنصر في قاعدة بيانات اللعبة، 2) حالة العنصر في تقدمي الشخصي، 3) حالة العنصر في PlayStation، 4) حالة المعلومة من ناحية موثوقيتها.

لا تعتبر وجود العنصر في مصدر خارجي دليلاً على أنني أنجزته. لا تعتبر غياب الكأس دليلاً كافياً على أن كل مهام اللعبة المرتبطة به متبقية. لا ترفع عداد الإنجاز الشخصي لعناصر Unknown. احتفظ بتاريخ التغييرات.

---

## 21. Sync Engine

الوظائف: Sync PlayStation Trophies, Sync Game Database, Sync Map Data, Sync Secrets, Sync Collectibles, Sync Sources, Sync User Progress.

اجعل كل نوع مزامنة مستقلاً. إذا فشل اتصال PSN، لا توقف بقية النظام.

أضف: Last Successful Sync, Next Scheduled Sync, Sync Errors, Sync History, Manual Retry, Automatic Retry. لا تنشئ تحديثات وهمية.

---

## 22. Smart Recommendations

اقترح المهام التالية بناءً على: المتطلبات المتبقية، موقع المهمة، قربها من مهام أخرى، الوقت المطلوب، متطلبات الفتح، إمكانية فواتها، علاقتها بالكؤوس، علاقتها بـ100%.

أنشئ نظام **NEXT BEST OBJECTIVE** يعرض أفضل مهمة تالية مع سبب اختيارها.

أنشئ أيضاً: Nearby Objectives, Missable Objectives, Easy Completions, Trophy Priority, 100% Priority, Secret Discovery Priority.

لا تعرض توصية تعتمد على حالة شخصية مجهولة دون توضيح ذلك.

---

## 23. User Map & Notes

أضف My Map مع: Personal Pins, Favorites, Notes, Custom Categories, Visited Locations, To Visit, Completed Locations.

اجعل الحفظ سحابياً. لا تطلب مني إضافة الصور. يمكن للنظام جلب الصور المنشورة علناً من مصادر مسموح بها وعرض روابطها مع نسبها للمصدر.

---

## 24. Backup & Security

Supabase Authentication, Row Level Security, Server-side API, Environment Variables, Encrypted Tokens, Audit Logs, Database Backups, Versioned Data, Export JSON, Import JSON, Restore, Undo.

لا تخزن كلمات مرور PSN. لا تضع API Keys في الواجهة. لا تسمح لأي مستخدم آخر بالوصول إلى بيانات تقدمي.

---

## 25. AI Reports

### Daily Report
التحديثات الجديدة، معلومات تم التحقق منها، مصادر تغيرت، تعارضات جديدة، بيانات تحتاج مراجعة.

### Progress Report
آخر تقدم مؤكد، الكؤوس المكتسبة، الكؤوس المتبقية، المهام غير المعروفة، المتطلبات غير المحققة، العناصر التي لم يتمكن النظام من تحديد حالتها.

### Completion Report
ما المطلوب للوصول إلى 100%، ما المطلوب للبلاتينيوم، ما المتبقي للاستكشاف الكامل، ما الذي لا يمكن التحقق منه آلياً.

---

## 26. Quality Assurance

استخدم Playwright. اختبر: Mobile 390px, Desktop, جميع التبويبات، جميع الأقسام، الخريطة، البحث، الفلاتر، المزامنة، تسجيل الدخول، قاعدة البيانات، الحفظ، الاستعادة، الكؤوس، العدادات، الدبابيس.

اختبر جميع الأزرار ثلاث مرات على الأقل. اختبر انقطاع الإنترنت والعودة. اختبر فشل PSN Sync. اختبر تعارض البيانات. اختبر استعادة نسخة احتياطية.

الشروط: Console Errors = 0, JavaScript Errors = 0, Duplicate IDs = 0, Broken Internal Links = 0, No Fake Data, No Dead Buttons, No Lost Progress.

التقط صوراً لجميع الشاشات وافحصها. لا تدّعِ تنفيذ اختبار لم يتم تنفيذه.

---

## 27. التسليم والنشر

لا تكتفِ بإرسال الكود. أنشئ المشروع فعلياً.

المطلوب: Frontend, Backend, Database Schema, AI Integration, PlayStation Integration (إذا كانت ممكنة وآمنة), Interactive Map, Autonomous Research, Progress Tracking, Scheduled Sync, Deployment.

انشر التطبيق على استضافة سحابية إذا كانت الصلاحيات تسمح.

جهّز: رابط التطبيق، رابط لوحة الإدارة، دليل إعداد قاعدة البيانات، إعدادات الربط، قائمة المكونات التي تعمل، قائمة المكونات غير المتاحة، نتائج الاختبارات.

لا تعرض مفاتيح سرية في التقرير. إذا احتاج النشر إلى موافقة أو إنشاء حساب أو ربط خدمة من جانبي، جهّز كل ما يمكن تنفيذه مسبقاً، وحدد فقط الخطوة الخارجية التي تتطلب موافقتي.

---

## 28. قواعد التنفيذ النهائية

1. لا تسألني أسئلة.
2. لا تطلب مني صوراً أو Screenshots.
3. لا تطلب مني إدخال أسماء المهام.
4. لا تطلب مني تحديث الحالات يدوياً — ملاحظة: اللعبة لا توفر واجهة لقراءة حالة إنجاز شخصي، لذا التعليم اليدوي هو الطريقة الوحيدة الموثوقة؛ اجعله سهلاً وسريعاً بدل محاولة إلغائه.
5. استخرج جميع بياناتي السابقة من ملفات الحزمة المرفقة (لا من أي محادثة).
6. ابحث عن المعلومات بنفسك.
7. حدّث البيانات بنفسك.
8. افصل البيانات المؤكدة عن غير المؤكدة.
9. لا تخترع أي تقدم شخصي.
10. لا تخترع أي موقع أو مكافأة.
11. لا تستخدم خريطة وهمية.
12. لا تخلط بين 100% وPlatinum.
13. لا تخلط بين PSN Trophies وIn-Game Progress.
14. لا تدّعِ وجود اتصال مباشر بالـPS5 دون إثبات.
15. حافظ على كل البيانات السابقة.
16. اجعل النظام قابلاً للتوسع.
17. اجعل المساعد يدير البحث والمزامنة والتحليل تلقائياً.
18. لا تنتظر تدخلي في المهام التي يمكن للنظام تنفيذها بنفسه.

### ترتيب الأولويات
1. جمع البيانات والتحقق منها.
2. بناء قاعدة البيانات.
3. الخريطة الحقيقية.
4. ربط PlayStation.
5. محرك الذكاء الاصطناعي.
6. مزامنة البيانات.
7. إدارة تقدم اللعبة.
8. Dashboard.
9. التصميم.
10. الاختبارات والنشر.

الهدف النهائي: بناء GTA VI Autonomous Manager؛ أنا ألعب، والنظام يتولى البحث والتوثيق والتحليل والمزامنة وإدارة خطة الوصول إلى 100% والبلاتينيوم بأقل تدخل مني.
