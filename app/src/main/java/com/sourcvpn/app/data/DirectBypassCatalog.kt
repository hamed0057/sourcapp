package com.sourcvpn.app.data

import com.sourcvpn.app.data.model.AppSettings

enum class DirectBypassCategory(val titleFa: String) {
    BANKS("بانک‌ها و درگاه‌های پرداخت"),
    SHOPPING_SERVICES("خدمات روزمره و فروشگاه‌ها"),
    MEDIA_MESSENGERS("رسانه و پیام‌رسان‌های ایرانی"),
    GOVERNMENT_ISP("اپراتورها، دولتی و دامنه‌های .ir")
}

data class DirectBypassPreset(
    val id: String,
    val titleFa: String,
    val subtitleFa: String,
    val domains: List<String>,
    val category: DirectBypassCategory
)

data class DirectRoutingResolution(
    val directDomains: List<String>,
    val uncheckedIrProxyDomains: List<String>
)

/**
 * Curated catalog of popular Iranian banks, payment gateways, services, apps, and ISPs
 * that users can individually tick/untick, plus normalization for custom personal domains.
 */
object DirectBypassCatalog {

    const val IR_TLD_PRESET_ID = "ir_tld"

    val presets: List<DirectBypassPreset> = listOf(
        // Banks & Payment
        DirectBypassPreset("shaparak", "شاپرک و درگاه پرداخت", "shaparak.ir · shaparak.com", listOf("shaparak.ir", "shaparak.com"), DirectBypassCategory.BANKS),
        DirectBypassPreset("bmi", "بانک ملی (بام)", "bmi.ir · sadadpsp.ir", listOf("bmi.ir", "sadadpsp.ir"), DirectBypassCategory.BANKS),
        DirectBypassPreset("mellat", "بانک ملت (به‌پرداخت)", "bankmellat.ir · behpardakht.com", listOf("bankmellat.ir", "behpardakht.com"), DirectBypassCategory.BANKS),
        DirectBypassPreset("saderat", "بانک صادرات", "bsi.ir · saderat.ir", listOf("bsi.ir", "saderat.ir"), DirectBypassCategory.BANKS),
        DirectBypassPreset("tejarat", "بانک تجارت", "tejaratbank.ir", listOf("tejaratbank.ir"), DirectBypassCategory.BANKS),
        DirectBypassPreset("sepah", "بانک سپه", "banksepah.ir · ebanksepah.ir", listOf("banksepah.ir", "ebanksepah.ir"), DirectBypassCategory.BANKS),
        DirectBypassPreset("pasargad", "بانک پاسارگاد (ویپاد)", "bpi.ir · pep.co.ir", listOf("bpi.ir", "pep.co.ir"), DirectBypassCategory.BANKS),
        DirectBypassPreset("saman", "بانک سامان", "sb24.ir · sep.ir", listOf("sb24.ir", "sep.ir"), DirectBypassCategory.BANKS),
        DirectBypassPreset("blu", "بلوبانک", "blu.bank · blubank.com", listOf("blu.bank", "blubank.com"), DirectBypassCategory.BANKS),
        DirectBypassPreset("shahr", "بانک شهر", "shahr-bank.ir", listOf("shahr-bank.ir"), DirectBypassCategory.BANKS),
        DirectBypassPreset("refah", "بانک رفاه", "refah-bank.ir", listOf("refah-bank.ir"), DirectBypassCategory.BANKS),
        DirectBypassPreset("keshavarzi", "بانک کشاورزی", "bki.ir", listOf("bki.ir"), DirectBypassCategory.BANKS),
        DirectBypassPreset("maskan", "بانک مسکن", "bank-maskan.ir", listOf("bank-maskan.ir"), DirectBypassCategory.BANKS),
        DirectBypassPreset("parsian", "بانک پارسیان", "parsian-bank.ir · pec.ir", listOf("parsian-bank.ir", "pec.ir"), DirectBypassCategory.BANKS),
        DirectBypassPreset("zarinpal", "زرین‌پال و دیجی‌پی", "zarinpal.com · mydigipay.com", listOf("zarinpal.com", "mydigipay.com"), DirectBypassCategory.BANKS),

        // Daily Services & Shopping
        DirectBypassPreset("digikala", "دیجی‌کالا", "digikala.com", listOf("digikala.com"), DirectBypassCategory.SHOPPING_SERVICES),
        DirectBypassPreset("snapp", "اسنپ و اسنپ‌فود", "snapp.ir · snappfood.ir", listOf("snapp.ir", "snappfood.ir", "snapp.market", "snapp.taxi"), DirectBypassCategory.SHOPPING_SERVICES),
        DirectBypassPreset("tapsi", "تپسی", "tapsi.ir · tapsi.cab", listOf("tapsi.ir", "tapsi.cab"), DirectBypassCategory.SHOPPING_SERVICES),
        DirectBypassPreset("divar", "دیوار", "divar.ir", listOf("divar.ir"), DirectBypassCategory.SHOPPING_SERVICES),
        DirectBypassPreset("torob", "ترب", "torob.com", listOf("torob.com"), DirectBypassCategory.SHOPPING_SERVICES),
        DirectBypassPreset("sheypoor", "شیپور", "sheypoor.com", listOf("sheypoor.com"), DirectBypassCategory.SHOPPING_SERVICES),
        DirectBypassPreset("alibaba", "علی‌بابا", "alibaba.ir", listOf("alibaba.ir"), DirectBypassCategory.SHOPPING_SERVICES),
        DirectBypassPreset("bazaar", "کافه‌بازار", "cafebazaar.ir", listOf("cafebazaar.ir"), DirectBypassCategory.SHOPPING_SERVICES),
        DirectBypassPreset("myket", "مایکت", "myket.ir", listOf("myket.ir"), DirectBypassCategory.SHOPPING_SERVICES),

        // Media & Messengers
        DirectBypassPreset("aparat", "آپارات", "aparat.com", listOf("aparat.com"), DirectBypassCategory.MEDIA_MESSENGERS),
        DirectBypassPreset("filimo", "فیلیمو", "filimo.com", listOf("filimo.com"), DirectBypassCategory.MEDIA_MESSENGERS),
        DirectBypassPreset("namava", "نماوا", "namava.ir", listOf("namava.ir"), DirectBypassCategory.MEDIA_MESSENGERS),
        DirectBypassPreset("rubika", "روبیکا", "rubika.ir", listOf("rubika.ir"), DirectBypassCategory.MEDIA_MESSENGERS),
        DirectBypassPreset("eitaa", "ایتا", "eitaa.com · eitaa.ir", listOf("eitaa.com", "eitaa.ir"), DirectBypassCategory.MEDIA_MESSENGERS),
        DirectBypassPreset("bale", "بله", "bale.ai", listOf("bale.ai"), DirectBypassCategory.MEDIA_MESSENGERS),
        DirectBypassPreset("varzesh3", "ورزش۳", "varzesh3.com", listOf("varzesh3.com"), DirectBypassCategory.MEDIA_MESSENGERS),

        // Government, ISPs & .ir TLD
        DirectBypassPreset(IR_TLD_PRESET_ID, "همه دامنه‌های .ir (عمومی)", "تمام سایت‌های با پسوند .ir", listOf("ir"), DirectBypassCategory.GOVERNMENT_ISP),
        DirectBypassPreset("mci", "همراه اول", "mci.ir", listOf("mci.ir"), DirectBypassCategory.GOVERNMENT_ISP),
        DirectBypassPreset("irancell", "ایرانسل", "irancell.ir · mtnirancell.ir", listOf("irancell.ir", "mtnirancell.ir"), DirectBypassCategory.GOVERNMENT_ISP),
        DirectBypassPreset("rightel", "رایتل", "rightel.ir", listOf("rightel.ir"), DirectBypassCategory.GOVERNMENT_ISP),
        DirectBypassPreset("shatel", "شاتل و مخابرات", "shatel.ir · tci.ir", listOf("shatel.ir", "tci.ir"), DirectBypassCategory.GOVERNMENT_ISP),
        DirectBypassPreset("gov", "دولت من، سجام و ثنا", "my.gov.ir · sejam.ir · adliran.ir", listOf("my.gov.ir", "sejam.ir", "adliran.ir"), DirectBypassCategory.GOVERNMENT_ISP)
    )

    private val domainRegex = Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+$")

    /**
     * Cleans user input such as "https://www.Example.com/login?a=1" into "example.com".
     * Returns null if invalid.
     */
    fun normalizeDomainInput(raw: String): String? {
        var cleaned = raw.trim().lowercase()
        if (cleaned.isEmpty()) return null
        cleaned = cleaned
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .substringBefore("?")
            .substringBefore("#")
            .substringBefore(":")
            .removePrefix("www.")
            .trim('.')
        if (cleaned.isEmpty() || cleaned.length > 253) return null
        if (cleaned == "ir") return "ir"
        return if (domainRegex.matches(cleaned)) cleaned else null
    }

    fun enabledPresetCount(settings: AppSettings): Int {
        val disabled = settings.disabledDirectPresetIds.orEmpty()
        return presets.count { it.id !in disabled }
    }

    fun resolveXrayRoutingRules(settings: AppSettings): DirectRoutingResolution {
        val disabled = settings.disabledDirectPresetIds.orEmpty()
        val custom = settings.customDirectDomains.orEmpty()
        val irTldEnabled = IR_TLD_PRESET_ID !in disabled

        val directSet = linkedSetOf<String>()
        val uncheckedIrProxySet = linkedSetOf<String>()

        for (preset in presets) {
            if (preset.id !in disabled) {
                preset.domains.forEach { d ->
                    directSet.add("domain:$d")
                }
            } else if (irTldEnabled && preset.id != IR_TLD_PRESET_ID) {
                // If user explicitly unchecked a famous .ir site while general *.ir is still checked,
                // force that site through proxy BEFORE domain:ir catches it!
                preset.domains.forEach { d ->
                    if (d.endsWith(".ir")) {
                        uncheckedIrProxySet.add("domain:$d")
                    }
                }
            }
        }

        for (rawCustom in custom) {
            val norm = normalizeDomainInput(rawCustom) ?: continue
            directSet.add("domain:$norm")
            // Custom user-added domain overrides any unchecked preset of the same domain
            uncheckedIrProxySet.remove("domain:$norm")
        }

        return DirectRoutingResolution(
            directDomains = directSet.toList(),
            uncheckedIrProxyDomains = uncheckedIrProxySet.toList()
        )
    }
}
