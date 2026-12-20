# Hero دفتر (Hero Ledger)

تطبيق أندرويد بسيط جداً لتسجيل مصاريف الشغل وإنتاج المكن **بالصوت**:
المشرف يقول مين خد كام، والتطبيق يملأ جدولاً مرتباً بالتاريخ والوقت
والإجمالي، ويشاركه مع المدير أو المهندس واتساب أو Word أو PDF.

A very simple Android app for recording work expenses and machine production
**by voice**: say who took how much, get an organized dated/timed table with
totals, and share it via WhatsApp, Word, or PDF.

<!-- لقطات الشاشة: أضف صوراً هنا بعد أول نشر / Screenshots: add images here after first publish -->

## المميزات / Features
- إملاء مصاريف جماعي: اسم + مبلغ لكل شخص، والاسم بلا مبلغ = صفر (حضور).
- جدول يومي: الاسم | الحضور ✓ | المصاريف، كشف أسبوعي لكل شخص، كشف شهري.
- إنتاج مكن بالوزن واللون (كيلو/شيكارة/جواني) وصافي كل لون من كل المكن.
- مشاركة مصاريف وإنتاج معاً دائماً: واتساب، Word ‏(.docx)، PDF.
- إرسال تلقائي اختياري عبر بوت Telegram، وملف Word شهري واحد في التنزيلات.
- صوت اختياري المصدر: جوجل، أو نموذج مصري أوفلاين (تنزيل مرة واحدة أو
  استيراد ملف من الجهاز)، أو مايك الكيبورد في النوتة.
- سؤال صوتي عن الحسابات، قفل PIN/بصمة اختياري، ويدجت، عربي/إنجليزي.

## التثبيت / Install
نزّل أحدث APK من صفحة Releases وثبّته. أندرويد 7+، ملف واحد لكل المعالجات.
Download the latest APK from Releases and install it. Android 7+, one
universal file for all ABIs.

## الخصوصية / Privacy
البيانات محلية على الجهاز، بلا حساب وبلا تتبع. الإنترنت فقط لإرسال Telegram
الاختياري وتنزيل نموذج الصوت الاختياري. توكن البوت يُحفظ مشفراً على الجهاز
فقط ولا يخرج في النسخ الاحتياطية.
Data stays on-device; no account, no tracking. Internet is only for optional
Telegram sending and the optional voice-model download. The bot token is
stored encrypted on-device only and excluded from backups.

## البناء / Build
يحتاج JDK 17 وAndroid SDK 35 وNDK ‏28.1 وCMake ‏3.31 وGradle ‏8.9:

```bash
bash scripts/fetch-whisper.sh
gradle --no-daemon testReleaseUnitTest assembleRelease
```

بدون ملف توقيع يُبنى APK غير موقّع للتجربة؛ التوقيع الرسمي بمفتاح خاص
خارج المستودع (`signing/` مستبعد من Git).
Without signing files this builds an unsigned APK for testing; official
releases are signed with a private key kept outside the repo
(`signing/` is gitignored).

## الترخيص / License
GPL-3.0 — انظر [LICENSE](LICENSE).
محرك الصوت [whisper.cpp](https://github.com/ggml-org/whisper.cpp) بترخيص MIT
(يُجلب بـ `scripts/fetch-whisper.sh` إلى `third_party/whisper.cpp` مع ترخيصه). نموذج الصوت المصري لا يُوزّع
مع التطبيق؛ يُنزّل أو يُستورد من المستخدم.
GPL-3.0 — see [LICENSE](LICENSE). The voice engine
[whisper.cpp](https://github.com/ggml-org/whisper.cpp) is MIT-licensed
(fetched by `scripts/fetch-whisper.sh` into `third_party/whisper.cpp` with its license). The Egyptian voice
model is not distributed with the app; users download or import it.
