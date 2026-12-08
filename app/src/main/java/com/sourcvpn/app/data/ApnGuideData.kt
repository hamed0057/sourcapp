package com.sourcvpn.app.data

data class OperatorApnPreset(
    val operatorNameFa: String,
    val nameField: String,
    val apnField: String,
    val protocolRecommendationFa: String,
    val tipFa: String
)

data class BrandApnGuide(
    val id: String,
    val brandNameFa: String,
    val subtitleFa: String,
    val pathBreadcrumbsFa: String,
    val stepsFa: List<String>,
    val proTipFa: String
)

object ApnGuideData {

    val operatorPresets = listOf(
        OperatorApnPreset(
            operatorNameFa = "همراه اول (MCI)",
            nameField = "MCI-Internet",
            apnField = "mcinet",
            protocolRecommendationFa = "پروتکل APN و رومینگ را روی IPv4/IPv6 قرار دهید",
            tipFa = "در صورت افت سرعت یا وصل نشدن روی همراه اول، قرار دادن APN Protocol و APN Roaming Protocol روی IPv4/IPv6 بسیار مؤثر است."
        ),
        OperatorApnPreset(
            operatorNameFa = "ایرانسل (Irancell)",
            nameField = "Irancell-Internet",
            apnField = "mtnirancell",
            protocolRecommendationFa = "پروتکل APN و رومینگ روی IPv4/IPv6 تنظیم شود و Proxy / Port خالی بماند",
            tipFa = "اگر روی ایرانسل اینترنت قطع و وصل می‌شود، یک بار حالت هواپیما را ۱۰ ثانیه روشن و خاموش کنید."
        ),
        OperatorApnPreset(
            operatorNameFa = "رایتل (Rightel)",
            nameField = "RighTel",
            apnField = "RighTel",
            protocolRecommendationFa = "پروتکل APN و رومینگ روی IPv4/IPv6 و نوع APN روی default,supl",
            tipFa = "در رایتل دقت کنید حروف بزرگ و کوچک RighTel دقیق وارد شود و فیلد Proxy حتماً خالی باشد."
        ),
        OperatorApnPreset(
            operatorNameFa = "شاتل موبایل (Shatel)",
            nameField = "Shatel Mobile",
            apnField = "shatelmobile",
            protocolRecommendationFa = "پروتکل APN و رومینگ روی IPv4/IPv6 و رومینگ داده (Data Roaming) روشن باشد",
            tipFa = "شاتل موبایل برای اتصال پایدار نیازمند فعال بودن Data Roaming در تنظیمات سیم‌کارت است."
        )
    )

    val brandGuides = listOf(
        BrandApnGuide(
            id = "samsung",
            brandNameFa = "سامسونگ (Samsung / One UI)",
            subtitleFa = "سری Galaxy A / S / M / Note",
            pathBreadcrumbsFa = "تنظیمات ← اتصالات (Connections) ← شبکه‌های تلفن همراه ← نام نقاط دسترسی (APN)",
            stepsFa = listOf(
                "وارد تنظیمات گوشی (Settings) شوید و گزینه Connections (اتصالات) را لمس کنید.",
                "گزینه Mobile networks (شبکه‌های تلفن همراه) را انتخاب کنید.",
                "روی Access Point Names (نام نقاط دسترسی) بزنید و سیم‌کارت اینترنتی خود را انتخاب کنید.",
                "از بالا سمت چپ/راست گزینه Add (افزودن) را بزنید.",
                "فیلد Name و APN را دقیقاً مطابق جدول اپراتور زیر وارد کنید (مثلاً mcinet یا mtnirancell).",
                "فیلدهای Proxy و Port را حتماً خالی بگذارید (Not set).",
                "به پایین اسکرول کنید و APN protocol و APN roaming protocol را روی IPv4/IPv6 قرار دهید.",
                "روی منوی سه‌نقطه بالا بزنید و Save (ذخیره) را انتخاب کنید، سپس تیک همین APN جدید را فعال کنید.",
                "در نهایت ۱۰ ثانیه حالت هواپیما (Airplane Mode) را روشن و خاموش کنید."
            ),
            proTipFa = "در گوشی‌های سامسونگ اگر گزینه سه‌نقطه «Reset to default» را بزنید و سپس APN protocol را روی IPv4/IPv6 بگذارید، بسیاری از اختلالات دیتای موبایل برطرف می‌شود."
        ),
        BrandApnGuide(
            id = "xiaomi",
            brandNameFa = "شیائومی / پوکو / ردمی (MIUI & HyperOS)",
            subtitleFa = "Xiaomi · Redmi · POCO",
            pathBreadcrumbsFa = "تنظیمات ← شبکه‌های تلفن همراه ← انتخاب سیم‌کارت ← نام نقاط دسترسی (APN)",
            stepsFa = listOf(
                "وارد Settings (تنظیمات) شوید و بخش Mobile networks یا SIM cards & mobile networks را باز کنید.",
                "روی سیم‌کارتی که اینترنت موبایل روی آن فعال است ضربه بزنید.",
                "گزینه Access Point Names (نام نقاط دسترسی) را انتخاب کنید.",
                "در پایین صفحه روی دکمه New APN (+ APN جدید) بزنید.",
                "فیلدهای Name و APN را مطابق اپراتور خود پر کنید (مثلاً mtnirancell یا mcinet).",
                "اطمینان حاصل کنید Proxy و Port هر دو روی Not set (خالی) باشند.",
                "گزینه APN protocol و APN roaming protocol را روی IPv4/IPv6 قرار دهید.",
                "در پایین صفحه روی More (بیشتر) بزنید و Save (ذخیره) را لمس کنید.",
                "در لیست APNها، نقطه آبی‌رنگ کنار APN جدید را انتخاب کنید و یک بار دیتا را خاموش و روشن کنید."
            ),
            proTipFa = "در HyperOS و MIUI همچنین وارد «تنظیمات ← باتری» شوید و برای SourcVPN حالت No restrictions (بدون محدودیت) را انتخاب کنید تا VPN در پس‌زمینه قطع نشود."
        ),
        BrandApnGuide(
            id = "huawei",
            brandNameFa = "هواوی و آنر (Huawei / Honor)",
            subtitleFa = "EMUI · MagicOS",
            pathBreadcrumbsFa = "تنظیمات ← شبکه تلفن همراه ← داده تلفن همراه ← نام نقاط دسترسی (APN)",
            stepsFa = listOf(
                "به Settings (تنظیمات) بروید و Mobile network (شبکه تلفن همراه) را انتخاب کنید.",
                "گزینه Mobile data (داده تلفن همراه) را باز کنید.",
                "روی Access Point Names (APNs) برای سیم‌کارت اینترنتی بزنید.",
                "از منوی سه‌نقطه بالا گزینه New APN را بزنید.",
                "مقدار Name و APN را مطابق اپراتور خود وارد کرده و Proxy / Port را خالی بگذارید.",
                "بخش APN protocol و APN roaming protocol را روی IPv4/IPv6 تنظیم کنید.",
                "تیک بالا (✓) را برای ذخیره بزنید و APN ساخته‌شده را انتخاب کنید."
            ),
            proTipFa = "در گوشی‌های هواوی و آنر از بخش «تنظیمات ← باتری ← راه‌اندازی برنامه (App launch)»، مدیریت خودکار SourcVPN را خاموش کنید تا اتصال پایدار بماند."
        ),
        BrandApnGuide(
            id = "aosp",
            brandNameFa = "پیکسل، نوکیا، موتورولا و اندروید خام",
            subtitleFa = "Google Pixel · Motorola · Nothing · OnePlus",
            pathBreadcrumbsFa = "تنظیمات ← Network & internet ← SIMs ← Access Point Names",
            stepsFa = listOf(
                "وارد Settings ← Network & internet (شبکه و اینترنت) شوید.",
                "روی SIMs (یا Internet ← آیکون چرخ‌دنده کنار نام اپراتور) ضربه بزنید.",
                "به پایین اسکرول کرده و Access Point Names (نام نقاط دسترسی) را انتخاب کنید.",
                "آیکون «+» بالا را بزنید و Name و APN اپراتور خود را وارد کنید.",
                "مطمئن شوید Proxy و Port خالی هستند و APN protocol و APN roaming protocol روی IPv4/IPv6 است.",
                "از منوی سه‌نقطه Save را بزنید و APN جدید را انتخاب کنید."
            ),
            proTipFa = "اگر روی اینترنت 5G/LTE پایداری پایین است، می‌توانید نوع شبکه (Preferred network type) را موقتاً روی 4G/LTE قرار دهید."
        )
    )
}
