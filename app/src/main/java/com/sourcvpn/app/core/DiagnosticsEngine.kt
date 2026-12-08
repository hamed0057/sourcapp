package com.sourcvpn.app.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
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
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

/**
 * Plain-Persian 4-step troubleshooter ("چرا وصل نمی‌شم؟"):
 *  1. اینترنت گوشی (Phone internet & DNS)
 *  2. وضعیت اشتراک و کانفیگ (Quota / Expiry / Config validity)
 *  3. دسترسی به سرور VPN (TCP reachability to server host:port)
 *  4. عبور واقعی ترافیک از سرور (Real HTTPS traffic through Xray)
 */
object DiagnosticsEngine {

    suspend fun runDiagnostics(
        context: Context,
        server: ServerConfig?,
        subscription: SubscriptionGroup?,
        settings: AppSettings,
        onProgress: (DiagnosticReport) -> Unit
    ): DiagnosticReport = withContext(Dispatchers.IO) {
        val networkTypeFa = detectNetworkTypeFa(context)
        val subQuota = if (subscription != null && !subscription.isStandalone) {
            JalaliCalendar.formatRemainingVolumeSentence(
                subscription.uploadBytes,
                subscription.downloadBytes,
                subscription.totalBytes
            )
        } else {
            "کانفیگ تکی"
        }
        val subExpiry = if (subscription != null && !subscription.isStandalone) {
            val rem = JalaliCalendar.formatRemainingDays(subscription.expireTimestampSeconds)
            val date = JalaliCalendar.formatDateNumeric(subscription.expireTimestampSeconds * 1000L)
            if (subscription.expireTimestampSeconds > 0L) "$rem ($date)" else rem
        } else {
            "—"
        }

        val steps = mutableListOf(
            DiagnosticStepResult("internet", "۱. اینترنت گوشی و شبکه"),
            DiagnosticStepResult("subscription", "۲. اعتبار و حجم اشتراک"),
            DiagnosticStepResult("server_reach", "۳. دسترسی به سرور VPN"),
            DiagnosticStepResult("traffic_pass", "۴. عبور واقعی ترافیک از سرور")
        )

        fun emit(running: Boolean = true, summary: String = "", action: String = "", exitLocation: String = "") {
            onProgress(
                DiagnosticReport(
                    isRunning = running,
                    completedAtMillis = if (running) 0L else System.currentTimeMillis(),
                    steps = steps.toList(),
                    overallSummaryFa = summary,
                    recommendedActionFa = action,
                    serverName = server?.name ?: "انتخاب نشده",
                    subscriptionName = subscription?.name ?: "بدون اشتراک",
                    subscriptionQuotaSummary = subQuota,
                    subscriptionExpirySummary = subExpiry,
                    networkTypeFa = networkTypeFa,
                    exitLocationDisplayFa = exitLocation
                )
            )
        }

        // --- STEP 1: Phone Internet ---
        steps[0] = steps[0].copy(status = DiagnosticStatus.RUNNING, summaryFa = "در حال بررسی اتصال اینترنت گوشی...")
        emit()

        val internetResult = checkPhoneInternet(context, networkTypeFa)
        steps[0] = internetResult
        emit()

        if (internetResult.status == DiagnosticStatus.FAILED) {
            steps[1] = steps[1].copy(status = DiagnosticStatus.WARNING, summaryFa = "به دلیل قطع اینترنت بررسی نشد")
            steps[2] = steps[2].copy(status = DiagnosticStatus.FAILED, summaryFa = "بدون اینترنت امکان دسترسی به سرور نیست")
            steps[3] = steps[3].copy(status = DiagnosticStatus.FAILED, summaryFa = "ترافیک عبور نمی‌کند")
            val finalReport = DiagnosticReport(
                isRunning = false,
                completedAtMillis = System.currentTimeMillis(),
                steps = steps.toList(),
                overallSummaryFa = "اینترنت گوشی شما قطع یا بسیار ناپایدار است.",
                recommendedActionFa = "ابتدا دیتای موبایل یا وای‌فای را بررسی کنید (یا حالت هواپیما را ۱۰ ثانیه روشن و خاموش کنید) و بخش آموزش تنظیم APN را چک کنید.",
                serverName = server?.name ?: "انتخاب نشده",
                subscriptionName = subscription?.name ?: "بدون اشتراک",
                subscriptionQuotaSummary = subQuota,
                subscriptionExpirySummary = subExpiry,
                networkTypeFa = networkTypeFa
            )
            onProgress(finalReport)
            return@withContext finalReport
        }

        // --- STEP 2: Subscription Quota & Expiry ---
        steps[1] = steps[1].copy(status = DiagnosticStatus.RUNNING, summaryFa = "در حال بررسی حجم و تاریخ انقضای اشتراک...")
        emit()

        val subCheck = checkSubscriptionHealth(server, subscription)
        steps[1] = subCheck
        emit()

        if (server == null) {
            steps[2] = steps[2].copy(status = DiagnosticStatus.FAILED, summaryFa = "هیچ سروری انتخاب نشده است")
            steps[3] = steps[3].copy(status = DiagnosticStatus.FAILED, summaryFa = "ابتدا اشتراک یا کانفیگ اضافه کنید")
            val finalReport = DiagnosticReport(
                isRunning = false,
                completedAtMillis = System.currentTimeMillis(),
                steps = steps.toList(),
                overallSummaryFa = "هنوز هیچ سروری انتخاب نکرده‌اید.",
                recommendedActionFa = "به تب «اشتراک‌ها» بروید، لینک اشتراک را اضافه کنید و یک سرور را انتخاب کنید.",
                serverName = "انتخاب نشده",
                subscriptionName = subscription?.name ?: "بدون اشتراک",
                subscriptionQuotaSummary = subQuota,
                subscriptionExpirySummary = subExpiry,
                networkTypeFa = networkTypeFa
            )
            onProgress(finalReport)
            return@withContext finalReport
        }

        // --- STEP 3: Server TCP Reachability ---
        steps[2] = steps[2].copy(status = DiagnosticStatus.RUNNING, summaryFa = "در حال بررسی پاسخ‌گویی سرور ${server.name}...")
        emit()

        val serverReach = checkServerReachability(server)
        steps[2] = serverReach
        emit()

        // --- STEP 4: Real Traffic Passing Through Xray ---
        steps[3] = steps[3].copy(status = DiagnosticStatus.RUNNING, summaryFa = "در حال تست عبور واقعی ترافیک از سرور...")
        emit()

        val (trafficStep, detectedLocation) = checkTrafficPassage(server, settings)
        steps[3] = trafficStep

        val (overall, recommendation) = buildVerdict(
            internet = steps[0],
            sub = steps[1],
            reach = steps[2],
            traffic = steps[3],
            isStaticIp = subscription?.isStaticIp == true
        )

        val finalReport = DiagnosticReport(
            isRunning = false,
            completedAtMillis = System.currentTimeMillis(),
            steps = steps.toList(),
            overallSummaryFa = overall,
            recommendedActionFa = recommendation,
            serverName = server.name,
            subscriptionName = subscription?.name ?: "کانفیگ تکی",
            subscriptionQuotaSummary = subQuota,
            subscriptionExpirySummary = subExpiry,
            networkTypeFa = networkTypeFa,
            exitLocationDisplayFa = detectedLocation
        )
        onProgress(finalReport)
        finalReport
    }

    private fun checkPhoneInternet(context: Context, networkTypeFa: String): DiagnosticStepResult {
        val airplaneOn = try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        } catch (_: Exception) {
            false
        }
        if (airplaneOn) {
            return DiagnosticStepResult(
                id = "internet",
                titleFa = "۱. اینترنت گوشی و شبکه",
                status = DiagnosticStatus.FAILED,
                summaryFa = "حالت هواپیما (Airplane Mode) روشن است.",
                tipFa = "حالت هواپیما را خاموش کنید و دوباره تست بگیرید."
            )
        }

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = cm?.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val hasNet = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)

        if (!hasNet) {
            return DiagnosticStepResult(
                id = "internet",
                titleFa = "۱. اینترنت گوشی و شبکه",
                status = DiagnosticStatus.FAILED,
                summaryFa = "هیچ اتصال Wi-Fi یا دیتای موبایلی فعال نیست.",
                tipFa = "اینترنت همراه یا وای‌فای را روشن کنید."
            )
        }

        // Test local connectivity (Iran-accessible + global fallback)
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
                        latencyMs = System.currentTimeMillis() - start
                    }
                }
                if (reachable) break
            } catch (_: Exception) {
            }
        }

        return if (reachable) {
            DiagnosticStepResult(
                id = "internet",
                titleFa = "۱. اینترنت گوشی و شبکه",
                status = DiagnosticStatus.PASSED,
                summaryFa = "اینترنت گوشی ($networkTypeFa) متصل و سالم است (${JalaliCalendar.toPersianDigits(latencyMs)} ms).",
                technicalDetail = "Network=$networkTypeFa, Latency=${latencyMs}ms"
            )
        } else {
            DiagnosticStepResult(
                id = "internet",
                titleFa = "۱. اینترنت گوشی و شبکه",
                status = DiagnosticStatus.FAILED,
                summaryFa = "شبکه $networkTypeFa وصل است ولی اینترنت پاسخ نمی‌دهد.",
                tipFa = "ممکن است بسته اینترنت شما تمام شده یا تنظیمات APN گوشی نیاز به اصلاح داشته باشد."
            )
        }
    }

    private fun checkSubscriptionHealth(
        server: ServerConfig?,
        subscription: SubscriptionGroup?
    ): DiagnosticStepResult {
        if (server == null) {
            return DiagnosticStepResult(
                id = "subscription",
                titleFa = "۲. اعتبار و حجم اشتراک",
                status = DiagnosticStatus.FAILED,
                summaryFa = "سروری انتخاب نشده است."
            )
        }
        if (subscription == null || subscription.isStandalone) {
            return DiagnosticStepResult(
                id = "subscription",
                titleFa = "۲. اعتبار و حجم اشتراک",
                status = DiagnosticStatus.PASSED,
                summaryFa = "کانفیگ تکی آماده اتصال (${server.protocol.displayName} · ${server.securitySummary})."
            )
        }

        val expired = JalaliCalendar.isExpired(subscription.expireTimestampSeconds)
        val exhausted = subscription.totalBytes > 0L && subscription.remainingBytes <= 0L

        return when {
            expired -> DiagnosticStepResult(
                id = "subscription",
                titleFa = "۲. اعتبار و حجم اشتراک",
                status = DiagnosticStatus.FAILED,
                summaryFa = "مدت اشتراک «${subscription.name}» به پایان رسیده است.",
                tipFa = "پس از تمدید اشتراک خود، دکمه «آپدیت اشتراک» را بزنید تا اطلاعات جدید دریافت شود."
            )

            exhausted -> DiagnosticStepResult(
                id = "subscription",
                titleFa = "۲. اعتبار و حجم اشتراک",
                status = DiagnosticStatus.FAILED,
                summaryFa = "حجم اشتراک «${subscription.name}» تمام شده است.",
                tipFa = "پس از شارژ مجدد اشتراک، دکمه «آپدیت اشتراک» را بزنید."
            )

            else -> DiagnosticStepResult(
                id = "subscription",
                titleFa = "۲. اعتبار و حجم اشتراک",
                status = DiagnosticStatus.PASSED,
                summaryFa = "اشتراک معتبر است (${JalaliCalendar.formatRemainingVolumeSentence(subscription.uploadBytes, subscription.downloadBytes, subscription.totalBytes)})."
            )
        }
    }

    private suspend fun checkServerReachability(server: ServerConfig): DiagnosticStepResult {
        if (server.protocol == ProtocolType.CUSTOM_JSON && server.address == "xray-json") {
            return DiagnosticStepResult(
                id = "server_reach",
                titleFa = "۳. دسترسی به سرور VPN",
                status = DiagnosticStatus.PASSED,
                summaryFa = "کانفیگ سفارشی Xray JSON شناسایی شد؛ اتصال در مرحله بعد بررسی می‌شود.",
                technicalDetail = "Custom Xray JSON outbound"
            )
        }

        // Check DNS first if hostname
        val resolvedIp = try {
            InetAddress.getByName(server.address).hostAddress
        } catch (_: Exception) {
            null
        }
        if (resolvedIp == null) {
            return DiagnosticStepResult(
                id = "server_reach",
                titleFa = "۳. دسترسی به سرور VPN",
                status = DiagnosticStatus.FAILED,
                summaryFa = "آدرس سرور توسط DNS شبکه شما پیدا نشد.",
                technicalDetail = "DNS lookup failed for ${server.address}",
                tipFa = "تنظیمات APN گوشی را بررسی کنید یا دکمه «آپدیت اشتراک» را بزنید."
            )
        }

        // UDP-based protocols (Hysteria2 / WireGuard / mKCP) do not listen on TCP -> verify via Xray in Step 4
        val isUdpOnly = server.protocol == ProtocolType.HYSTERIA2 ||
            server.protocol == ProtocolType.WIREGUARD ||
            server.network.equals("kcp", ignoreCase = true) ||
            server.network.equals("mkcp", ignoreCase = true)
        if (isUdpOnly) {
            return DiagnosticStepResult(
                id = "server_reach",
                titleFa = "۳. دسترسی به سرور VPN",
                status = DiagnosticStatus.PASSED,
                summaryFa = "آدرس سرور ${server.protocol.displayName} (بستر UDP) شناسایی شد؛ تست اتصال در مرحله بعد انجام می‌شود.",
                technicalDetail = "DNS OK (${server.protocol.displayName} UDP port=${server.port})"
            )
        }

        val tcpMs = ServerTester.testTcpPing(resolvedIp, server.port, timeoutMs = 4500)
        return if (tcpMs > 0) {
            DiagnosticStepResult(
                id = "server_reach",
                titleFa = "۳. دسترسی به سرور VPN",
                status = DiagnosticStatus.PASSED,
                summaryFa = "سرور در دسترس است (پینگ پایه ${JalaliCalendar.toPersianDigits(tcpMs)} ms).",
                technicalDetail = "TCP OK port=${server.port}, rtt=${tcpMs}ms"
            )
        } else {
            DiagnosticStepResult(
                id = "server_reach",
                titleFa = "۳. دسترسی به سرور VPN",
                status = DiagnosticStatus.FAILED,
                summaryFa = "اپراتور شما اجازه دسترسی به این سرور/پورت را نمی‌دهد یا سرور خاموش است.",
                technicalDetail = "TCP timeout port=${server.port}",
                tipFa = "ابتدا «آپدیت اشتراک» را بزنید. اگر مشکل پابرجاست، تنظیمات APN را چک کنید یا سرور دیگری انتخاب نمایید."
            )
        }
    }

    private suspend fun checkTrafficPassage(
        server: ServerConfig,
        settings: AppSettings
    ): Pair<DiagnosticStepResult, String> {
        val vpnStatus = VpnStateHolder.status.value

        // If VPN is already running on this server, verify live local HTTP proxy + Country/City
        if (vpnStatus.isConnected && vpnStatus.activeServerId == server.id) {
            val start = System.currentTimeMillis()
            val locInfo = ExitLocationResolver.resolve(viaLocalProxy = true)
            if (locInfo != null) {
                val rtt = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                return DiagnosticStepResult(
                    id = "traffic_pass",
                    titleFa = "۴. عبور واقعی ترافیک از سرور",
                    status = DiagnosticStatus.PASSED,
                    summaryFa = "ترافیک با موفقیت از سرور عبور می‌کند · موقعیت: ${locInfo.displayFa} (${JalaliCalendar.toPersianDigits(rtt)} ms).",
                    technicalDetail = "Live proxy OK, Location=${locInfo.countryCode}/${locInfo.cityRaw}, RTT=${rtt}ms"
                ) to locInfo.displayFa
            }
        }

        // Otherwise (or if live check failed), run direct Xray outbound delay probe!
        val xrayDelay = ServerTester.testSingleServerRealDelay(server, settings)
        return if (xrayDelay > 0) {
            val liveNote = if (vpnStatus.state == VpnConnectionState.CONNECTED_NO_TRAFFIC) {
                "هسته Xray سالم است (${JalaliCalendar.toPersianDigits(xrayDelay)} ms) اما تونل اندروید نیاز به قطع و وصل مجدد دارد."
            } else {
                "عبور ترافیک از هسته Xray تایید شد (پینگ واقعی ${JalaliCalendar.toPersianDigits(xrayDelay)} ms)."
            }
            val status = if (vpnStatus.state == VpnConnectionState.CONNECTED_NO_TRAFFIC) {
                DiagnosticStatus.WARNING
            } else {
                DiagnosticStatus.PASSED
            }
            DiagnosticStepResult(
                id = "traffic_pass",
                titleFa = "۴. عبور واقعی ترافیک از سرور",
                status = status,
                summaryFa = liveNote,
                technicalDetail = "Xray measureOutboundDelay=${xrayDelay}ms"
            ) to vpnStatus.exitLocationDisplayFa.orEmpty()
        } else {
            DiagnosticStepResult(
                id = "traffic_pass",
                titleFa = "۴. عبور واقعی ترافیک از سرور",
                status = DiagnosticStatus.FAILED,
                summaryFa = "ارتباط برقرار شد اما ترافیک اینترنت از این سرور عبور نمی‌کند.",
                technicalDetail = "Xray outbound test failed",
                tipFa = "ممکن است حجم تمام شده، ساعت گوشی اشتباه باشد (برای VMess/TLS مهم است)، یا این پروتکل روی اپراتور شما اختلال داشته باشد."
            ) to ""
        }
    }

    private fun buildVerdict(
        internet: DiagnosticStepResult,
        sub: DiagnosticStepResult,
        reach: DiagnosticStepResult,
        traffic: DiagnosticStepResult,
        isStaticIp: Boolean
    ): Pair<String, String> {
        return when {
            sub.status == DiagnosticStatus.FAILED ->
                "مشکل از وضعیت حجم یا اعتبار اشتراک است." to
                    "پس از تمدید اشتراک خود، دکمه «آپدیت اشتراک» را بزنید تا سرورها مجدداً فعال شوند."

            reach.status == DiagnosticStatus.FAILED ->
                "گوشی شما به سرور VPN دسترسی ندارد." to
                    if (isStaticIp) {
                        "این اشتراک IP ثابت است. ابتدا اشتراک را «به‌روزرسانی» کنید یا تنظیمات APN گوشی را چک کنید. در صورت ادامه مشکل، تصویر این گزارش را برای پشتیبانی بفرستید."
                    } else {
                        "اشتراک را به‌روزرسانی کنید، سرور دیگری را امتحان کنید یا تنظیمات APN گوشی خود را بررسی کنید."
                    }

            traffic.status == DiagnosticStatus.FAILED ->
                "دسترسی به سرور وجود دارد اما ترافیک از آن عبور نمی‌کند." to
                    "تنظیم خودکار تاریخ و ساعت گوشی را بررسی کنید، یک بار اشتراک را آپدیت کنید و اگر همچنان وصل نشد، تصویر همین گزارش را برای پشتیبانی بفرستید."

            traffic.status == DiagnosticStatus.WARNING ->
                "سرور سالم است اما اتصال فعلی نیاز به راه‌اندازی مجدد دارد." to
                    "VPN را یک بار قطع و دوباره وصل کنید."

            internet.status == DiagnosticStatus.PASSED && traffic.status == DiagnosticStatus.PASSED ->
                "همه‌چیز سالم است! اینترنت، سرور و عبور ترافیک تایید شدند." to
                    "می‌توانید با خیال راحت از اتصال استفاده کنید یا برای بررسی سرعت، «تست سرعت» بگیرید."

            else ->
                "بررسی انجام شد." to "در صورت نیاز تصویر گزارش را برای پشتیبانی ارسال کنید."
        }
    }

    fun detectNetworkTypeFa(context: Context): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return "نامشخص"
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "قطع"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "اینترنت موبایل"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "کابل شبکه"
            else -> "شبکه فعال"
        }
    }
}
