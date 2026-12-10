package com.sourcvpn.app.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import com.sourcvpn.app.data.model.AppLanguage
import com.sourcvpn.app.data.model.AppSettings
import com.sourcvpn.app.data.model.DiagnosticReport
import com.sourcvpn.app.data.model.DiagnosticStatus
import com.sourcvpn.app.data.model.DiagnosticStepResult
import com.sourcvpn.app.data.model.ProtocolType
import com.sourcvpn.app.data.model.ServerConfig
import com.sourcvpn.app.data.model.SubscriptionGroup
import com.sourcvpn.app.data.model.VpnConnectionState
import com.sourcvpn.app.util.JalaliCalendar
import com.sourcvpn.app.vpn.VpnStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * 5-Step Connection Troubleshooter (FA / EN / RU):
 *  1. Phone Internet & Network
 *  2. DNS Health & Resolution (NEW in v3.6.0)
 *  3. Subscription Validity & Quota
 *  4. VPN Server Reachability (TCP / UDP)
 *  5. Real Traffic Passing Through Xray
 */
object DiagnosticsEngine {

    private fun tr(lang: AppLanguage, fa: String, en: String, ru: String): String = when (lang) {
        AppLanguage.FA -> fa
        AppLanguage.EN -> en
        AppLanguage.RU -> ru
    }

    private fun digits(lang: AppLanguage, v: Number): String =
        if (lang == AppLanguage.FA) JalaliCalendar.toPersianDigits(v.toString()) else v.toString()

    suspend fun runDiagnostics(
        context: Context,
        server: ServerConfig?,
        subscription: SubscriptionGroup?,
        settings: AppSettings,
        onProgress: (DiagnosticReport) -> Unit
    ): DiagnosticReport = withContext(Dispatchers.IO) {
        val lang = settings.language
        val networkType = detectNetworkType(context, lang)
        val subQuota = if (subscription != null && !subscription.isStandalone) {
            JalaliCalendar.formatRemainingVolumeSentence(
                subscription.uploadBytes,
                subscription.downloadBytes,
                subscription.totalBytes,
                lang
            )
        } else {
            tr(lang, "کانفیگ تکی", "Standalone config", "Отдельный конфиг")
        }
        val subExpiry = if (subscription != null && !subscription.isStandalone) {
            val rem = JalaliCalendar.formatRemainingDays(subscription.expireTimestampSeconds, language = lang)
            val date = JalaliCalendar.formatDateNumeric(subscription.expireTimestampSeconds * 1000L, lang)
            if (subscription.expireTimestampSeconds > 0L) "$rem ($date)" else rem
        } else {
            "—"
        }

        val t1 = tr(lang, "۱. اینترنت گوشی و شبکه", "1. Phone Internet & Network", "1. Интернет и сеть")
        val t2 = tr(lang, "۲. سلامت DNS و نام‌یابی دامنه", "2. DNS Health & Resolution", "2. Проверка DNS")
        val t3 = tr(lang, "۳. اعتبار و حجم اشتراک", "3. Subscription & Quota", "3. Статус подписки")
        val t4 = tr(lang, "۴. دسترسی به سرور VPN", "4. VPN Server Reachability", "4. Доступность сервера VPN")
        val t5 = tr(lang, "۵. عبور واقعی ترافیک از سرور", "5. Real Xray Traffic Check", "5. Проверка трафика через Xray")

        val steps = mutableListOf(
            DiagnosticStepResult("internet", t1),
            DiagnosticStepResult("dns_health", t2),
            DiagnosticStepResult("subscription", t3),
            DiagnosticStepResult("server_reach", t4),
            DiagnosticStepResult("traffic_pass", t5)
        )

        val notSelectedLabel = tr(lang, "انتخاب نشده", "Not selected", "Не выбран")
        val noSubLabel = tr(lang, "بدون اشتراک", "No subscription", "Без подписки")

        fun emit(running: Boolean = true, summary: String = "", action: String = "", exitLocation: String = "") {
            onProgress(
                DiagnosticReport(
                    isRunning = running,
                    completedAtMillis = if (running) 0L else System.currentTimeMillis(),
                    steps = steps.toList(),
                    overallSummaryFa = summary,
                    recommendedActionFa = action,
                    serverName = server?.name ?: notSelectedLabel,
                    subscriptionName = subscription?.name ?: noSubLabel,
                    subscriptionQuotaSummary = subQuota,
                    subscriptionExpirySummary = subExpiry,
                    networkTypeFa = networkType,
                    exitLocationDisplayFa = exitLocation
                )
            )
        }

        // --- STEP 1: Phone Internet ---
        steps[0] = steps[0].copy(
            status = DiagnosticStatus.RUNNING,
            summaryFa = tr(lang, "در حال بررسی اتصال اینترنت گوشی...", "Checking internet connectivity...", "Проверка интернета...")
        )
        emit()

        val internetResult = checkPhoneInternet(context, networkType, t1, lang)
        steps[0] = internetResult
        emit()

        if (internetResult.status == DiagnosticStatus.FAILED) {
            steps[1] = steps[1].copy(status = DiagnosticStatus.FAILED, summaryFa = tr(lang, "بدون اینترنت امکان تست DNS نیست", "Skipped — no internet", "Пропущено — нет интернета"))
            steps[2] = steps[2].copy(status = DiagnosticStatus.WARNING, summaryFa = tr(lang, "به دلیل قطع اینترنت بررسی نشد", "Not checked while offline", "Не проверено офлайн"))
            steps[3] = steps[3].copy(status = DiagnosticStatus.FAILED, summaryFa = tr(lang, "بدون اینترنت امکان دسترسی به سرور نیست", "Cannot reach server offline", "Нет доступа без интернета"))
            steps[4] = steps[4].copy(status = DiagnosticStatus.FAILED, summaryFa = tr(lang, "ترافیک عبور نمی‌کند", "No traffic passing", "Трафик не проходит"))
            val finalReport = DiagnosticReport(
                isRunning = false,
                completedAtMillis = System.currentTimeMillis(),
                steps = steps.toList(),
                overallSummaryFa = tr(lang, "اینترنت گوشی شما قطع یا بسیار ناپایدار است.", "Your phone's internet is offline or unstable.", "Интернет на телефоне отсутствует или нестабилен."),
                recommendedActionFa = tr(
                    lang,
                    "ابتدا دیتای موبایل یا وای‌فای را بررسی کنید (یا حالت هواپیما را ۱۰ ثانیه روشن و خاموش کنید) و بخش آموزش تنظیم APN را چک کنید.",
                    "Check Mobile Data or Wi-Fi (toggle Airplane Mode for 10s) and verify your APN settings.",
                    "Проверьте Wi-Fi или мобильную сеть (включите/выключите авиарежим на 10 сек) и настройки APN."
                ),
                serverName = server?.name ?: notSelectedLabel,
                subscriptionName = subscription?.name ?: noSubLabel,
                subscriptionQuotaSummary = subQuota,
                subscriptionExpirySummary = subExpiry,
                networkTypeFa = networkType
            )
            onProgress(finalReport)
            return@withContext finalReport
        }

        // --- STEP 2: DNS Health & Resolution ---
        steps[1] = steps[1].copy(
            status = DiagnosticStatus.RUNNING,
            summaryFa = tr(lang, "در حال بررسی پاسخ‌گویی DNS شبکه و سرورهای DNS...", "Testing DNS resolution & latency...", "Проверка DNS и задержки...")
        )
        emit()

        val dnsResult = checkDnsHealth(settings, t2, lang)
        steps[1] = dnsResult
        emit()

        // --- STEP 3: Subscription Quota & Expiry ---
        steps[2] = steps[2].copy(
            status = DiagnosticStatus.RUNNING,
            summaryFa = tr(lang, "در حال بررسی حجم و تاریخ انقضای اشتراک...", "Checking subscription quota & expiry...", "Проверка объёма и срока подписки...")
        )
        emit()

        val subCheck = checkSubscriptionHealth(server, subscription, t3, lang)
        steps[2] = subCheck
        emit()

        if (server == null) {
            steps[3] = steps[3].copy(status = DiagnosticStatus.FAILED, summaryFa = tr(lang, "هیچ سروری انتخاب نشده است", "No server selected", "Сервер не выбран"))
            steps[4] = steps[4].copy(status = DiagnosticStatus.FAILED, summaryFa = tr(lang, "ابتدا اشتراک یا کانفیگ اضافه کنید", "Add a subscription or config first", "Сначала добавьте подписку или конфиг"))
            val finalReport = DiagnosticReport(
                isRunning = false,
                completedAtMillis = System.currentTimeMillis(),
                steps = steps.toList(),
                overallSummaryFa = tr(lang, "هنوز هیچ سروری انتخاب نکرده‌اید.", "No server selected yet.", "Сервер ещё не выбран."),
                recommendedActionFa = tr(
                    lang,
                    "به تب «اشتراک‌ها» بروید، لینک اشتراک را اضافه کنید و یک سرور را انتخاب کنید.",
                    "Go to Subscriptions, import your link, and select a server.",
                    "Перейдите в «Подписки», добавьте ссылку и выберите сервер."
                ),
                serverName = notSelectedLabel,
                subscriptionName = subscription?.name ?: noSubLabel,
                subscriptionQuotaSummary = subQuota,
                subscriptionExpirySummary = subExpiry,
                networkTypeFa = networkType
            )
            onProgress(finalReport)
            return@withContext finalReport
        }

        // --- STEP 4: Server TCP/UDP Reachability ---
        steps[3] = steps[3].copy(
            status = DiagnosticStatus.RUNNING,
            summaryFa = tr(lang, "در حال بررسی پاسخ‌گویی سرور ${server.name}...", "Testing reachability to ${server.name}...", "Проверка доступности ${server.name}...")
        )
        emit()

        val serverReach = checkServerReachability(server, t4, lang)
        steps[3] = serverReach
        emit()

        // --- STEP 5: Real Traffic Passing Through Xray ---
        steps[4] = steps[4].copy(
            status = DiagnosticStatus.RUNNING,
            summaryFa = tr(lang, "در حال تست عبور واقعی ترافیک از سرور...", "Testing real encrypted traffic via Xray...", "Проверка реального трафика через Xray...")
        )
        emit()

        val (trafficStep, detectedLocation) = checkTrafficPassage(server, settings, t5, lang)
        steps[4] = trafficStep

        val (overall, recommendation) = buildVerdict(
            internet = steps[0],
            dns = steps[1],
            sub = steps[2],
            reach = steps[3],
            traffic = steps[4],
            isStaticIp = subscription?.isStaticIp == true,
            lang = lang
        )

        val finalReport = DiagnosticReport(
            isRunning = false,
            completedAtMillis = System.currentTimeMillis(),
            steps = steps.toList(),
            overallSummaryFa = overall,
            recommendedActionFa = recommendation,
            serverName = server.name,
            subscriptionName = subscription?.name ?: tr(lang, "کانفیگ تکی", "Standalone config", "Отдельный конфиг"),
            subscriptionQuotaSummary = subQuota,
            subscriptionExpirySummary = subExpiry,
            networkTypeFa = networkType,
            exitLocationDisplayFa = detectedLocation
        )
        onProgress(finalReport)
        finalReport
    }

    private fun checkPhoneInternet(
        context: Context,
        networkType: String,
        title: String,
        lang: AppLanguage
    ): DiagnosticStepResult {
        val airplaneOn = try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        } catch (_: Exception) {
            false
        }
        if (airplaneOn) {
            return DiagnosticStepResult(
                id = "internet",
                titleFa = title,
                status = DiagnosticStatus.FAILED,
                summaryFa = tr(lang, "حالت هواپیما (Airplane Mode) روشن است.", "Airplane Mode is turned on.", "Включён режим полёта."),
                tipFa = tr(lang, "حالت هواپیما را خاموش کنید و دوباره تست بگیرید.", "Turn off Airplane Mode and retry.", "Выключите режим полёта и повторите.")
            )
        }

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = cm?.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val hasNet = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)

        if (!hasNet) {
            return DiagnosticStepResult(
                id = "internet",
                titleFa = title,
                status = DiagnosticStatus.FAILED,
                summaryFa = tr(lang, "هیچ اتصال Wi-Fi یا دیتای موبایلی فعال نیست.", "No active Wi-Fi or Mobile Data connection.", "Нет активного Wi-Fi или мобильной сети."),
                tipFa = tr(lang, "اینترنت همراه یا وای‌فای را روشن کنید.", "Enable Wi-Fi or Mobile Data.", "Включите Wi-Fi или мобильные данные.")
            )
        }

        val directClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
        val testEndpoints = listOf(
            "https://connectivitycheck.gstatic.com/generate_204",
            "https://captive.apple.com/hotspot-detect.html",
            "https://www.aparat.com/"
        )
        var reachable = false
        var latencyMs = 0L
        for (url in testEndpoints) {
            val start = System.currentTimeMillis()
            try {
                val req = Request.Builder().url(url).head().build()
                directClient.newCall(req).execute().use { resp ->
                    if (resp.code in 200..399) {
                        reachable = true
                        latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                    }
                }
                if (reachable) break
            } catch (_: Exception) {
            }
        }

        return if (reachable) {
            DiagnosticStepResult(
                id = "internet",
                titleFa = title,
                status = DiagnosticStatus.PASSED,
                summaryFa = tr(
                    lang,
                    "اینترنت گوشی ($networkType) متصل و سالم است (${digits(lang, latencyMs)} ms).",
                    "Internet ($networkType) is online and healthy (${latencyMs} ms).",
                    "Интернет ($networkType) работает нормально (${latencyMs} ms)."
                ),
                technicalDetail = "Network=$networkType, Latency=${latencyMs}ms"
            )
        } else {
            DiagnosticStepResult(
                id = "internet",
                titleFa = title,
                status = DiagnosticStatus.FAILED,
                summaryFa = tr(
                    lang,
                    "شبکه $networkType وصل است ولی اینترنت پاسخ نمی‌دهد.",
                    "$networkType is connected, but internet is not responding.",
                    "Сеть $networkType подключена, но интернет не отвечает."
                ),
                tipFa = tr(
                    lang,
                    "ممکن است بسته اینترنت شما تمام شده یا تنظیمات APN گوشی نیاز به اصلاح داشته باشد.",
                    "Check your data plan or review Mobile APN settings.",
                    "Проверьте баланс трафика или настройки APN."
                )
            )
        }
    }

    private suspend fun checkDnsHealth(
        settings: AppSettings,
        title: String,
        lang: AppLanguage
    ): DiagnosticStepResult {
        val hostsToProbe = listOf("cloudflare.com", "google.com")
        var resolvedCount = 0
        var bestMs = Long.MAX_VALUE
        for (host in hostsToProbe) {
            val start = System.currentTimeMillis()
            try {
                val addr = InetAddress.getByName(host)
                if (!addr.hostAddress.isNullOrBlank()) {
                    resolvedCount++
                    val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                    if (elapsed < bestMs) bestMs = elapsed
                }
            } catch (_: Exception) {
            }
        }

        // Also check reachability of user's configured primary DNS on port 53 (TCP quick check)
        val dnsHost = settings.primaryDns.ifBlank { "1.1.1.1" }
        val dnsTcpMs = ServerTester.testTcpPing(dnsHost, 53, timeoutMs = 2500)

        return when {
            resolvedCount >= 1 && bestMs <= 1200L -> DiagnosticStepResult(
                id = "dns_health",
                titleFa = title,
                status = DiagnosticStatus.PASSED,
                summaryFa = tr(
                    lang,
                    "DNS شبکه سالم است (${digits(lang, bestMs)} ms) · DNS تنظیم‌شده: $dnsHost",
                    "DNS resolution is healthy (${bestMs} ms) · Configured DNS: $dnsHost",
                    "DNS работает корректно (${bestMs} ms) · DNS: $dnsHost"
                ),
                technicalDetail = "DNS resolved=$resolvedCount/2, best=${bestMs}ms, primaryDns=$dnsHost (tcp53=${dnsTcpMs}ms)"
            )

            resolvedCount >= 1 -> DiagnosticStepResult(
                id = "dns_health",
                titleFa = title,
                status = DiagnosticStatus.WARNING,
                summaryFa = tr(
                    lang,
                    "پاسخ‌گویی DNS کند است (${digits(lang, bestMs)} ms).",
                    "DNS resolution is slow (${bestMs} ms).",
                    "Медленный ответ DNS (${bestMs} ms)."
                ),
                tipFa = tr(
                    lang,
                    "در تنظیمات DNS برنامه می‌توانید بین Cloudflare (1.1.1.1) و Google (8.8.8.8) جابه‌جا شوید.",
                    "Try switching between Cloudflare (1.1.1.1) and Google (8.8.8.8) in DNS Settings.",
                    "Попробуйте сменить DNS на Cloudflare (1.1.1.1) или Google (8.8.8.8) в настройках."
                ),
                technicalDetail = "Slow DNS best=${bestMs}ms, primaryDns=$dnsHost"
            )

            else -> DiagnosticStepResult(
                id = "dns_health",
                titleFa = title,
                status = DiagnosticStatus.FAILED,
                summaryFa = tr(
                    lang,
                    "DNS شبکه قادر به ترجمه دامنه‌ها نیست.",
                    "System DNS failed to resolve domain names.",
                    "Системный DNS не может разрешить домены."
                ),
                tipFa = tr(
                    lang,
                    "در تنظیمات گوشی، Private DNS را بررسی کرده یا تنظیمات APN را روی IPv4/IPv6 قرار دهید.",
                    "Check Android Private DNS settings or set APN Protocol to IPv4/IPv6.",
                    "Проверьте Private DNS на телефоне или установите APN протокол IPv4/IPv6."
                ),
                technicalDetail = "System DNS failed for probe hosts"
            )
        }
    }

    private fun checkSubscriptionHealth(
        server: ServerConfig?,
        subscription: SubscriptionGroup?,
        title: String,
        lang: AppLanguage
    ): DiagnosticStepResult {
        if (server == null) {
            return DiagnosticStepResult(
                id = "subscription",
                titleFa = title,
                status = DiagnosticStatus.FAILED,
                summaryFa = tr(lang, "سروری انتخاب نشده است.", "No server is selected.", "Сервер не выбран.")
            )
        }
        if (subscription == null || subscription.isStandalone) {
            return DiagnosticStepResult(
                id = "subscription",
                titleFa = title,
                status = DiagnosticStatus.PASSED,
                summaryFa = tr(
                    lang,
                    "کانفیگ تکی آماده اتصال (${server.protocol.displayName} · ${server.securitySummary}).",
                    "Standalone config ready (${server.protocol.displayName} · ${server.securitySummary}).",
                    "Отдельный конфиг готов (${server.protocol.displayName} · ${server.securitySummary})."
                )
            )
        }

        val expired = JalaliCalendar.isExpired(subscription.expireTimestampSeconds)
        val exhausted = subscription.totalBytes > 0L && subscription.remainingBytes <= 0L

        return when {
            expired -> DiagnosticStepResult(
                id = "subscription",
                titleFa = title,
                status = DiagnosticStatus.FAILED,
                summaryFa = tr(
                    lang,
                    "مدت اشتراک «${subscription.name}» به پایان رسیده است.",
                    "Subscription \"${subscription.name}\" has expired.",
                    "Срок подписки «${subscription.name}» истёк."
                ),
                tipFa = tr(
                    lang,
                    "پس از تمدید اشتراک خود، دکمه «آپدیت اشتراک» را بزنید تا اطلاعات جدید دریافت شود.",
                    "After renewing, tap Update Sub to refresh your servers.",
                    "После продления нажмите «Обновить» для загрузки серверов."
                )
            )

            exhausted -> DiagnosticStepResult(
                id = "subscription",
                titleFa = title,
                status = DiagnosticStatus.FAILED,
                summaryFa = tr(
                    lang,
                    "حجم اشتراک «${subscription.name}» تمام شده است.",
                    "Traffic quota for \"${subscription.name}\" is exhausted.",
                    "Трафик подписки «${subscription.name}» исчерпан."
                ),
                tipFa = tr(
                    lang,
                    "پس از شارژ مجدد اشتراک، دکمه «آپدیت اشتراک» را بزنید.",
                    "After recharging your plan, tap Update Sub.",
                    "После пополнения трафика обновите подписку."
                )
            )

            else -> DiagnosticStepResult(
                id = "subscription",
                titleFa = title,
                status = DiagnosticStatus.PASSED,
                summaryFa = tr(
                    lang,
                    "اشتراک معتبر است (${JalaliCalendar.formatRemainingVolumeSentence(subscription.uploadBytes, subscription.downloadBytes, subscription.totalBytes)}).",
                    "Subscription is active and valid.",
                    "Подписка активна и действительна."
                )
            )
        }
    }

    private suspend fun checkServerReachability(
        server: ServerConfig,
        title: String,
        lang: AppLanguage
    ): DiagnosticStepResult {
        if (server.protocol == ProtocolType.CUSTOM_JSON && server.address == "xray-json") {
            return DiagnosticStepResult(
                id = "server_reach",
                titleFa = title,
                status = DiagnosticStatus.PASSED,
                summaryFa = tr(
                    lang,
                    "کانفیگ سفارشی Xray JSON شناسایی شد؛ اتصال در مرحله بعد بررسی می‌شود.",
                    "Custom Xray JSON config detected; verified in next step.",
                    "Обнаружен Xray JSON; проверка на следующем шаге."
                ),
                technicalDetail = "Custom Xray JSON outbound"
            )
        }

        val resolvedIp = try {
            InetAddress.getByName(server.address).hostAddress
        } catch (_: Exception) {
            null
        }
        if (resolvedIp == null) {
            return DiagnosticStepResult(
                id = "server_reach",
                titleFa = title,
                status = DiagnosticStatus.FAILED,
                summaryFa = tr(
                    lang,
                    "آدرس سرور توسط DNS شبکه شما پیدا نشد.",
                    "Server hostname could not be resolved by DNS.",
                    "Не удалось разрешить адрес сервера через DNS."
                ),
                technicalDetail = "DNS lookup failed for ${server.address}",
                tipFa = tr(
                    lang,
                    "تنظیمات APN گوشی را بررسی کنید یا دکمه «آپدیت اشتراک» را بزنید.",
                    "Check APN settings or tap Update Sub to get fresh addresses.",
                    "Проверьте APN или обновите подписку."
                )
            )
        }

        val isUdpOnly = server.protocol == ProtocolType.HYSTERIA2 ||
            server.protocol == ProtocolType.WIREGUARD ||
            server.network.equals("kcp", ignoreCase = true) ||
            server.network.equals("mkcp", ignoreCase = true)
        if (isUdpOnly) {
            return DiagnosticStepResult(
                id = "server_reach",
                titleFa = title,
                status = DiagnosticStatus.PASSED,
                summaryFa = tr(
                    lang,
                    "آدرس سرور ${server.protocol.displayName} (بستر UDP) شناسایی شد؛ تست اتصال در مرحله بعد انجام می‌شود.",
                    "${server.protocol.displayName} (UDP) endpoint resolved; verified in next step.",
                    "Адрес ${server.protocol.displayName} (UDP) найден; проверка далее."
                ),
                technicalDetail = "DNS OK (${server.protocol.displayName} UDP port=${server.port})"
            )
        }

        val tcpMs = ServerTester.testTcpPing(resolvedIp, server.port, timeoutMs = 4500)
        return if (tcpMs > 0) {
            DiagnosticStepResult(
                id = "server_reach",
                titleFa = title,
                status = DiagnosticStatus.PASSED,
                summaryFa = tr(
                    lang,
                    "سرور در دسترس است (پینگ پایه ${digits(lang, tcpMs)} ms).",
                    "Server is reachable (base TCP ping ${tcpMs} ms).",
                    "Сервер доступен (TCP-пинг ${tcpMs} ms)."
                ),
                technicalDetail = "TCP OK port=${server.port}, rtt=${tcpMs}ms"
            )
        } else {
            DiagnosticStepResult(
                id = "server_reach",
                titleFa = title,
                status = DiagnosticStatus.FAILED,
                summaryFa = tr(
                    lang,
                    "اپراتور شما اجازه دسترسی به این سرور/پورت را نمی‌دهد یا سرور خاموش است.",
                    "Your ISP is blocking this server/port or the server is down.",
                    "Провайдер блокирует сервер/порт или сервер недоступен."
                ),
                technicalDetail = "TCP timeout port=${server.port}",
                tipFa = tr(
                    lang,
                    "ابتدا «آپدیت اشتراک» را بزنید. اگر مشکل پابرجاست، تنظیمات APN را چک کنید یا سرور دیگری انتخاب نمایید.",
                    "Tap Update Sub first. If it persists, check APN settings or try another server.",
                    "Сначала обновите подписку. Затем проверьте APN или выберите другой сервер."
                )
            )
        }
    }

    private suspend fun checkTrafficPassage(
        server: ServerConfig,
        settings: AppSettings,
        title: String,
        lang: AppLanguage
    ): Pair<DiagnosticStepResult, String> {
        val vpnStatus = VpnStateHolder.status.value

        if (vpnStatus.isConnected && vpnStatus.activeServerId == server.id) {
            val start = System.currentTimeMillis()
            val locInfo = ExitLocationResolver.resolve(viaLocalProxy = true)
            if (locInfo != null) {
                val rtt = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                val locDisplay = ExitLocationResolver.formatLocalizedExitLocation(
                    locInfo.countryCode, locInfo.cityRaw, locInfo.displayFa, lang
                )
                return DiagnosticStepResult(
                    id = "traffic_pass",
                    titleFa = title,
                    status = DiagnosticStatus.PASSED,
                    summaryFa = tr(
                        lang,
                        "ترافیک با موفقیت از سرور عبور می‌کند · موقعیت: $locDisplay (${digits(lang, rtt)} ms).",
                        "Traffic passes smoothly · Exit: $locDisplay (${rtt} ms).",
                        "Трафик проходит успешно · Локация: $locDisplay (${rtt} ms)."
                    ),
                    technicalDetail = "Live proxy OK, Location=${locInfo.countryCode}/${locInfo.cityRaw}, RTT=${rtt}ms"
                ) to locDisplay
            }
        }

        val xrayDelay = ServerTester.testSingleServerRealDelay(server, settings)
        return if (xrayDelay > 0) {
            val liveNote = if (vpnStatus.state == VpnConnectionState.CONNECTED_NO_TRAFFIC) {
                tr(
                    lang,
                    "هسته Xray سالم است (${digits(lang, xrayDelay)} ms) اما تونل اندروید نیاز به قطع و وصل مجدد دارد.",
                    "Xray core is healthy (${xrayDelay} ms), but the VPN tunnel needs a reconnect.",
                    "Ядро Xray работает (${xrayDelay} ms), но туннель нужно переподключить."
                )
            } else {
                tr(
                    lang,
                    "عبور ترافیک از هسته Xray تایید شد (پینگ واقعی ${digits(lang, xrayDelay)} ms).",
                    "Encrypted traffic verified via Xray core (real delay ${xrayDelay} ms).",
                    "Трафик через Xray подтверждён (задержка ${xrayDelay} ms)."
                )
            }
            val status = if (vpnStatus.state == VpnConnectionState.CONNECTED_NO_TRAFFIC) {
                DiagnosticStatus.WARNING
            } else {
                DiagnosticStatus.PASSED
            }
            DiagnosticStepResult(
                id = "traffic_pass",
                titleFa = title,
                status = status,
                summaryFa = liveNote,
                technicalDetail = "Xray measureOutboundDelay=${xrayDelay}ms"
            ) to vpnStatus.exitLocationDisplayFa.orEmpty()
        } else {
            DiagnosticStepResult(
                id = "traffic_pass",
                titleFa = title,
                status = DiagnosticStatus.FAILED,
                summaryFa = tr(
                    lang,
                    "ارتباط برقرار شد اما ترافیک اینترنت از این سرور عبور نمی‌کند.",
                    "Connected to server, but internet traffic is not passing through.",
                    "Подключение есть, но интернет-трафик не проходит."
                ),
                technicalDetail = "Xray outbound test failed",
                tipFa = tr(
                    lang,
                    "ممکن است حجم تمام شده، ساعت گوشی اشتباه باشد (برای VMess/TLS مهم است)، یا این پروتکل روی اپراتور شما اختلال داشته باشد.",
                    "Ensure automatic date/time is enabled (required for VMess/TLS), update your subscription, or try another protocol.",
                    "Проверьте авто-время на телефоне (важно для VMess/TLS), обновите подписку или смените сервер."
                )
            ) to ""
        }
    }

    private fun buildVerdict(
        internet: DiagnosticStepResult,
        dns: DiagnosticStepResult,
        sub: DiagnosticStepResult,
        reach: DiagnosticStepResult,
        traffic: DiagnosticStepResult,
        isStaticIp: Boolean,
        lang: AppLanguage
    ): Pair<String, String> {
        return when {
            dns.status == DiagnosticStatus.FAILED ->
                tr(lang, "DNS شبکه دچار اختلال است.", "Network DNS resolution failed.", "Сбой разрешения DNS.") to
                    tr(
                        lang,
                        "تنظیمات APN گوشی را روی IPv4/IPv6 قرار دهید یا Private DNS گوشی را خاموش کرده و دوباره امتحان کنید.",
                        "Set APN Protocol to IPv4/IPv6 or disable Private DNS in system settings and retry.",
                        "Установите APN IPv4/IPv6 или отключите Private DNS в настройках системы."
                    )

            sub.status == DiagnosticStatus.FAILED ->
                tr(lang, "مشکل از وضعیت حجم یا اعتبار اشتراک است.", "Subscription quota or validity issue.", "Проблема со сроком или трафиком подписки.") to
                    tr(
                        lang,
                        "پس از تمدید اشتراک خود، دکمه «آپدیت اشتراک» را بزنید تا سرورها مجدداً فعال شوند.",
                        "Renew your subscription and tap Update Sub to reactivate servers.",
                        "Продлите подписку и нажмите «Обновить»."
                    )

            reach.status == DiagnosticStatus.FAILED ->
                tr(lang, "گوشی شما به سرور VPN دسترسی ندارد.", "Cannot reach the VPN server.", "Нет доступа к серверу VPN.") to
                    if (isStaticIp) {
                        tr(
                            lang,
                            "این اشتراک IP ثابت است. ابتدا اشتراک را «به‌روزرسانی» کنید یا تنظیمات APN گوشی را چک کنید. در صورت ادامه مشکل، تصویر این گزارش را برای پشتیبانی بفرستید.",
                            "This is a Static IP plan. Update the subscription, check APN settings, or share this report with support.",
                            "Это статик IP. Обновите подписку, проверьте APN или отправьте отчёт в поддержку."
                        )
                    } else {
                        tr(
                            lang,
                            "اشتراک را به‌روزرسانی کنید، سرور دیگری را امتحان کنید یا تنظیمات APN گوشی خود را بررسی کنید.",
                            "Update your subscription, switch to another server, or review APN settings.",
                            "Обновите подписку, выберите другой сервер или проверьте APN."
                        )
                    }

            traffic.status == DiagnosticStatus.FAILED ->
                tr(lang, "دسترسی به سرور وجود دارد اما ترافیک از آن عبور نمی‌کند.", "Server reachable, but tunnel traffic is blocked.", "Сервер доступен, но трафик не проходит.") to
                    tr(
                        lang,
                        "تنظیم خودکار تاریخ و ساعت گوشی را بررسی کنید، یک بار اشتراک را آپدیت کنید و اگر همچنان وصل نشد، تصویر همین گزارش را برای پشتیبانی بفرستید.",
                        "Check Automatic Date & Time, refresh your subscription, and share this report if the issue persists.",
                        "Проверьте автонастройку даты и времени, обновите подписку и отправьте отчёт в поддержку."
                    )

            traffic.status == DiagnosticStatus.WARNING ->
                tr(lang, "سرور سالم است اما اتصال فعلی نیاز به راه‌اندازی مجدد دارد.", "Server is healthy; tunnel needs reconnect.", "Сервер исправен; требуется переподключение.") to
                    tr(lang, "VPN را یک بار قطع و دوباره وصل کنید.", "Disconnect and reconnect VPN once.", "Отключите и снова подключите VPN.")

            internet.status == DiagnosticStatus.PASSED && traffic.status == DiagnosticStatus.PASSED ->
                tr(lang, "همه‌چیز سالم است! اینترنت، DNS، سرور و عبور ترافیک تایید شدند.", "Everything looks great! Internet, DNS, Server & Traffic verified.", "Всё отлично! Интернет, DNS, сервер и трафик работают.") to
                    tr(lang, "می‌توانید با خیال راحت از اتصال استفاده کنید یا برای بررسی سرعت، «تست سرعت» بگیرید.", "You're ready to browse safely, or run Speed Test to check throughput.", "Можно спокойно пользоваться или запустить тест скорости.")

            else ->
                tr(lang, "بررسی انجام شد.", "Diagnostics finished.", "Диагностика завершена.") to
                    tr(lang, "در صورت نیاز تصویر گزارش را برای پشتیبانی ارسال کنید.", "You can share this report image if needed.", "При необходимости поделитесь отчётом.")
        }
    }

    fun detectNetworkType(context: Context, lang: AppLanguage = AppLanguage.FA): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return tr(lang, "نامشخص", "Unknown", "Неизвестно")
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            ?: return tr(lang, "قطع", "Offline", "Офлайн")
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> tr(lang, "اینترنت موبایل", "Mobile Data", "Мобильная сеть")
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> tr(lang, "کابل شبکه", "Ethernet", "Ethernet")
            else -> tr(lang, "شبکه فعال", "Active Network", "Активная сеть")
        }
    }

    fun detectNetworkTypeFa(context: Context): String = detectNetworkType(context, AppLanguage.FA)
}
