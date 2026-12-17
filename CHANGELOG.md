# سجل التغييرات

## 0.4.20 (versionCode 26)
- مخرج من شاشة الخطر: زرار «إعدادات» صغير تحت الشاشة السودا، بيضغط عليه المستخدم ثانيتين (بيمتلي قدام عينه وهو ضاغط) فيفتحله إعدادات التطبيق. دوسة عادية مش بتعمل حاجة، فالطفل مش هيعدي من هنا بالغلط.
- الشاشة السودا مش بتغطي شاشات التطبيق نفسه خلاص: أول ما الإعدادات أو القائمة أو أي شاشة من التطبيق تفتح، الشاشة السودا بتبعد، ولو كانت ظاهرة بتتشال. الفحص من الشاشة نفسها كل لحظة، مش علامة محفوظة.
- بعد ما تخرج من الشاشة السودا بالزرار، بتبعد نص دقيقة قبل ما ترجع، فمش بترجع تقفل عليك الإعدادات وانت بتظبطها.
- الشاشة السودا بتخلي شاشة الجهاز منوّرة طول ما هي ظاهرة.
- كل حاجة ليها مفتاحها لوحدها: «تحذير القرب بالكلام»، «تعتيم الصورة»، «شاشة الخطر»، «تعديل الإعدادات من شاشة الخطر» (جديد، شغال افتراضي)، «تنبيه الإضاءة الضعيفة»، و«نزّل التحديثات لوحدها». المفتاح القديم «تنبيه المسافة» كان بيعمل تلات حاجات مع بعض، واتقسم تلات مفاتيح.
- «نزّل التحديثات لوحدها» لما يتقفل: مفيش فحص ولا تنزيل من غير ما تدوس «افحص التحديثات دلوقتي»، ومفيش تثبيت بيفتح لوحده.
- سطر بالعربي البسيط تحت كل مفتاح: بيقول بيعمل إيه لما يشتغل وبيعمل إيه لما يتقفل، من غير كلام تقني.
- «للأطفال فقط»: أي وش جوه مسافة التحذير بيتحسب طفل مهما قال تقدير السن. المقابل إن كبير واقف عند المسافة دي هيسمع التحذير كمان، وده أرخص من طفل يضيع من الحماية.
- تنبيه الكاميرا المتغطية بقى بيكشف الغطا في أوضة منوّرة، والأوضة الضلمة بقت بتتحسب ضلمة مش متغطية، وبيتنبه لها بهدوء من غير جملة «الكاميرا متغطية».

## 0.4.19 (versionCode 25)
- «مسافة التحذير» بقت بالسنتيمتر بدل الرقم المجرد: من ١٥ لـ ٦٠ سم، والافتراضي ١٥ سم. التحذير بيشتغل عند المسافة اللي بتحددها، والشريط تحت بيوريك المسافة اللي الكاميرا شايفاها دلوقتي.
- الرقم تقدير من الكاميرا مش قياس: عرض وش الطفل وزاوية الكاميرا مش معروفين بالظبط، فـ١٥ سم بتشتغل بين ١٠ و٢٠ سم تقريبًا على الأجهزة المختلفة. الإعدادات بتقول ده جنب الرقم.
- مفتاح لوحده لتنبيه المسافة، مستقل عن مفتاح شاشة الخطر وعن مفتاح إنذار القرب. لما تقفله مفيش تنبيه ولا تعتيم على أساس القرب، وتنبيه الكاميرا المتغطية وباقي الحماية بيفضلوا شغالين.
- شاشة الخطر بقت مثلث تحذير أحمر كبير وخلاص، من غير كلمة «خطر»: العلامة لوحدها هي الرسالة على نفس الشاشة السودا. مفتاح إطفاء الشاشة زي ما هو.
- صوتين للتنبيهات، الاتنين هاديين: «صوت هادي» (الافتراضي) بيطلب، و«صوت حازم» بيأمر من غير ما يزعق. الإنذار الروبوت اتشال خلاص، وكل جمل التنبيه بتتقال بصوت الجهاز العربي؛ التسجيلات القديمة بقت احتياطي بس لو الجهاز مفيهوش صوت عربي.
- الإعدادات المحفوظة بتترجع لـ ١٥ سم بعد التحديث: الرقم القديم (0.60–1.60) مش بيتحوّل، لأن ١٥ سم هو الرقم اللي اتطلب بالاسم.
- إصلاح: طفل قريب جدًا كان ممكن يفلت من الحماية لو وشه اتقطع عند حافة الصورة أو الكاميرا ما لاقتهوش؛ الوش اللي بيلمس حافتي الصورة بقى بيتقرأ كأنه مالي الشاشة، والحالة بتتمسك ٨ ثواني لو آخر قراية كانت عند الشاشة.
- إصلاح: الجملة اللي بيكتبها المستخدم كانت بتتسكت لو الصوت المختار من مجموعة الأصوات كان غير الإنذار الروبوت. بقت مستقلة عن أي اختيار.

## 0.4.18 (versionCode 24)
- «جملة التحذير»: بقت انت اللي بتكتب الجملة اللي التطبيق بيقولها لما الطفل يقرب، والتطبيق بيقولها بصوت الجهاز العربي نفسه. الجملة الافتراضية «من فضلك ابعد عن الشاشة». مفيش أصوات مرفقة ولا أنماط صوت.
- زر «جرّب» جنب الجملة بيسمّعك اللي كتبته فورًا قبل ما تحفظ.
- لو الجهاز مش فيه صوت عربي، الإعدادات بتقول ده بوضوح والتطبيق بيكمل بالتحذير المسجّل، فالحماية ما بتسكتش.
- شاشة الخطر السودا (العين و«خطر») بقى ليها مفتاح لوحدها: تقفلها وتسيب التحذير الصوتي شغال، أو تقفل الصوت وتسيب الشاشة، من غير ما تغيّر وضع الإخراج التلاتي. الاتنين مستقلين ومش بيسكتوا بعض. ولو قفلت الشاشة، الصورة بتفضل زي ما هي من غير تعتيم ولا قطع، والطفل بيسمع التحذير بس.
- التثبيت بيفتح لوحده أول ما التنزيل يوصل 100%، من غير ما تدوس زرار. أندرويد لسه بيسأل سؤال التأكيد بتاعه للتطبيقات اللي بتتثبت من برّه المتجر.
- لما التثبيت من التطبيق يكون مقفول، التطبيق بيوديك على طول لصفحة التطبيق في «تثبيت تطبيقات مش معروفة»، وبيرجع يكمّل التثبيت لوحده لما ترجع بعد ما تسمح. الإعداد العام بيبقى بديل بس لو الجهاز مش فيه الصفحة دي.
- إصلاح التنزيل اللي كان بيرجع من الأول: لو السيرفر بعت الملف كله بدل الجزء اللي فاضل، التطبيق بيحتفظ باللي نزل و بيكمل عليه، فالشريط بيوصل 100% من غير ما ينط ويرجع لصفر.
- النسبة بتبدأ من المكان اللي وقف عنده بعد أي انقطاع، وملف الجزء ما بيتمسحش غير لو كان أطول من الملف الأصلي أو البصمة مش مطابقة.

## 0.4.17 (versionCode 23)
- زر «التحديثات الجديدة» في الإعدادات: يفتح تفاصيل النسخة اللي على الجهاز، باسمها وتاريخها، واللي اتضاف واللي اتغير واللي اتصلح فيها.
- التطبيق يفتح نفس الشاشة لوحده مرة واحدة بعد التحديث، وما يفتحهاش تاني لنفس النسخة.
- تفاصيل الإصدارات جوه التطبيق نفسه (ملف مضغوط مع الـAPK)، فتشتغل من غير إنترنت ومن غير ما تسأل GitHub.
- نقطة خضراء على صف فحص التحديثات لما يكون فيه إصدار أحدث، وتختفي أول ما التحديث يتثبت أو يبدأ ينزل.
- شاشة تنزيل التحديث: نسبة حقيقية، وحجم نزل من الإجمالي بالميجا، وسرعة التنزيل، وتنبيه إنه يستنى وما يقفلش التطبيق وما يطفيش الشبكة.
- لو الشبكة قطعت، التنزيل يستنى مكانه ويكمل لوحده أول ما ترجع، من غير ما يبدأ من الأول. والتنزيل بيكمل لو قفل التطبيق وفتحه تاني (خدمة في المقدمة وسجل تنزيل محفوظ)، والشاشة ما بتتقفلش وهو بينزل.
- حالة نجاح «التحديث تم بنجاح» مع زر يفتح النسخة الجديدة، وحالة فشل بتقول السبب بالعربي مع «جرّب تاني».
- أصوات التنبيهات: الإنذار الروبوت وتحذير قريب وتحذير أقوى اختيار واحد بينهم (راديو)، وإطفاء الصوت المختار بيسيبهم كلهم مقفولين. العد التنازلي وصوت الشاشة السوداء والتشجيع وتنبيهات الكاميرا ليها مفاتيحها لوحدها وبتشتغل مع أي اختيار.

## 0.4.16 (versionCode 22)
- الفحص تلقائي عند فتح التطبيق أو الرجوع له، ويتكرر كل ١٠ دقايق وهو مفتوح. مفيش فحص دوري في الخلفية.
- سطر «افحص التحديثات دلوقتي» جنب الجرس في أول الإعدادات. الضغطة تبدأ الفحص فوراً وتعرض النتيجة.
- التنزيل لا يبدأ إلا بعد مطابقة بصمة التوقيع، والفحص لا يعيد تنزيل ملف جاهز أو يكرر تنزيل شغّال. التنزيل الناقص يكمل في المحاولة التالية.

## 0.4.13 (versionCode 18)
- The app now wears the shield from the brand artwork: adaptive launcher icon (background, foreground and a monochrome layer for themed icons), matching legacy icons for launchers that ignore adaptive icons, and the shield as the system splash icon.
- The loading artwork is unchanged: the wordmark, the shine and the star are as approved.

## 0.4.15 (versionCode 21)
- The proximity alert and its robot voice are enabled by default; users can turn them off in settings. The proximity sound-group switch also defaults on.
- A one-time first-launch notice says the proximity alert is on and points to settings.
- At the 70% voice threshold, the robot warning interrupts the clip already playing. The interrupted warning does not resume afterward.
- README updated to describe the new default and interrupt behavior.

## 0.4.14 (versionCode 20)
- The sensitivity box beside the slider now looks like a field: wider, brighter, with a visible edge, and «اكتب الرقم هنا» under it, so it is clear the number can be typed and not only slid. Same setting, same range 0.60 to 1.60, same saved value.
- Optional proximity warning: the bundled robotic voice asks the child to move back at 70% of the existing screen-off threshold; the vector eye and «خطر» screen appears if the child moves closer. Both thresholds use the existing sensitivity control.
- Three output modes: screen only, voice only, or both. The manual sound test is available in settings.
- Separate switches for the robot warning, each existing warning group, and the two camera alerts. Video audio is ducked while an alert plays and restored afterward.
- Unit tests and Paparazzi snapshots pass. The Android 8.0 (API 26) emulator install-and-launch check is run by main-branch CI.

## 0.4.13 (versionCode 19)
- The app is called Smart TV: launcher label and the in-app header. The Arabic line in the loading artwork is unchanged.
- New icon from the approved artwork: the flat screen with the shield inside, as an adaptive icon (background gradient, foreground mark, monochrome layer for themed icons), legacy square and round mipmaps, and the splash icon.
- The loading artwork itself is unchanged: wordmark, shine and star.

## 0.4.12 (versionCode 17)
- Says out loud when the camera is covered or its permission is gone, with its own switch, and shows the same on screen. The app no longer looks like it is protecting a screen it cannot see.
- Updates are found by themselves: a daily check, compared by versionCode, the download happens in the background with a percentage, and one tap opens Android's own install prompt.
- The release's signer is checked before anything is downloaded, so an APK that could never install is never fetched.
- A partial download resumes instead of starting over; a failed check or download retries on the next run.
- If Android blocks installs from the app, the install button takes him straight to that setting.

## 0.4.11 (versionCode 16)
- Spoken distance warnings: 15 recorded Arabic lines in three stages (slightly close, still coming, screen off), plus a countdown before the screen turns off and a praise line when the child backs away.
- Never the same line twice in a row: each warning is drawn from its stage's pool, skipping the one just used.
- A switch in settings turns the warnings on or off. On by default.
- The video is ducked to 18% while a line plays, and the warning stops the moment the child backs off.
- Nothing about the child is recorded or counted.

## 0.4.10 (versionCode 15)

- إصلاح اختيار ملف التحديث: التطبيق يختار الآن ملف APK المطابق لأولوية المعماريات التي يعلنها أندرويد، بدلًا من تنزيل أول ملف في قائمة GitHub.
- استخدام النسخة الشاملة عند عدم معرفة المعمارية أو عدم توفر ملف متخصص مناسب.
- إضافة اختبارات لاختيار ARM32 وARM64 وx86_64 والنسخة الشاملة، ورفض روابط التنزيل غير الآمنة.
- تعريب اسم التطبيق الظاهر والوثائق وصفحة التحميل وملاحظات الإصدار.
- إصلاح إنشاء ملاحظات النشر حتى لا تفسّر أوامر الصدفة أسماء الملفات المكتوبة بين علامات Markdown.

## 0.4.9 (versionCode 14)

- توفير أربع حزم APK: ARM32 وARM64 وx86_64 وUniversal.
- فحص محتويات المعماريات قبل التوقيع وبعده.
- الحفاظ على شهادة التوقيع نفسها المستخدمة في خط الإصدار السابق.
- التحقق من اسم الحزمة ورقم الإصدار والمحاذاة وبصمات SHA-256 للملفات المنشورة.

## 0.4.8 (versionCode 13)

- إصلاح توافق حزمة التطبيق مع أجهزة أندرويد 8 من خلال دعم مكتبات ARM المناسبة.
- الإبقاء على إمكانية التثبيت على الإصدارات الأحدث من أندرويد.

## 0.4.7 (versionCode 12)

- تغيير الاسم الظاهر للتطبيق إلى Smart TV مع الحفاظ على معرّف الحزمة com.yasser.tvdim.
- إصلاح منطق شاشة البداية حتى لا يؤخر تشغيل الكاميرا أو يظل مفعّلًا بعد طلب إذن الكاميرا.
- إضافة تشغيل الفيديو التجريبي تلقائيًا عند تعذر تشغيل الفيديو الذي اختاره المستخدم.
- تحرير صور الإطارات المؤقتة بعد تحليلها لتقليل استهلاك الذاكرة.
- تحديث التوثيق والصور وهوية المشروع.

## 0.4.6 (versionCode 11)

- إضافة حركة بداية أفقية يمكن تخطيها دون تأخير تشغيل الكاميرا.
- إخفاء عناصر التحكم معًا أثناء المشاهدة، وإظهارها عند التعتيم أو التحذير.
- ترتيب أفضل للهواتف والشاشات الضيقة.
- استبدال شريط التبويبات بقائمة صغيرة للإعدادات واختيار الوضع.
- دعم كتابة الحساسية كرقم دقيق إلى جانب شريط التمرير.
- قبول الأرقام العربية والفاصلة العشرية في إعداد الحساسية.

## 0.4.5 (versionCode 10)

- إضافة تحذير عند استمرار الظلام وعدم ظهور وجه لمدة أربع ثوانٍ.
- قياس الإضاءة من إطارات الكاميرا، وليس من الفيديو المعروض أو واجهة التطبيق.
- إلغاء التحذير عند ظهور وجه أو تحسن الإضاءة.

## 0.4.4 (versionCode 9)

- إمكانية طي شريط المسافة الآمنة وإظهاره بزر سهم.
- استمرار اكتشاف الوجه والتعتيم حتى عند إخفاء الشريط.
- الحفاظ على معرّف الحزمة المتوافق مع خط التحديث السابق.

## 0.4.3 (versionCode 8)

- تحديث الواجهة إلى الوضع الليلي مع ألوان مميزة للحالة الآمنة والتحذير والإيقاف.
- إضافة مؤشر دائري للمسافة وشريط حالة سفلي.
- تحسين شاشة الاقتراب الشديد ولوحة الإعدادات.

## 0.4.2

- تغيير اسم التطبيق إلى Smart TV Safety.
- إضافة فحص التحديثات من GitHub Releases.
- إضافة حماية للأجهزة البطيئة وتحسين التوقيع.

## 0.4.1 وما قبلها

- إصدارات أولية لتقدير قرب الوجه وتعتيم الفيديو، مع وضعي الأطفال والجميع ونموذج تقدير العمر.
