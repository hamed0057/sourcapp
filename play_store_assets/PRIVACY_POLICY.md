# Privacy Policy — SourcVPN

**Last Updated:** December 2026

SourcVPN is a standalone, user-configured VPN client powered by Xray-core. We are committed to protecting your privacy and complying with Google Play's VpnService and User Data policies.

## 1. Use of Android `VpnService`
- SourcVPN uses Android's `VpnService` API strictly to establish a local, encrypted device-level tunnel to the remote VPN server configured directly by the user.
- Traffic routing (including optional Per-App split tunneling and direct-bypass domain lists) happens entirely on-device inside Xray-core.
- SourcVPN does not operate, sell, or bundle third-party servers, and does not redirect or monetize user traffic.

## 2. Data Collection & Zero-Logs Policy
- **No Personal Data Collected:** SourcVPN does not require registration, accounts, email addresses, phone numbers, or payments.
- **No Browsing Logs:** We do not log, monitor, store, or transmit browsing history, DNS queries, traffic destinations, IP addresses, or connection timestamps to any external server.
- **On-Device Storage Only:** User-imported server configurations, subscription URLs, per-app selections, and preferences are stored strictly in private on-device app storage.
- **Installed Apps List (Split Tunneling):** When you open Per-App VPN settings, Android's package query (`ACTION_MAIN` / `CATEGORY_LAUNCHER`) is used locally on your device only to display your apps for split tunneling. This list never leaves your device.
- **Camera Permission:** Requested only when you explicitly tap "Scan QR" to read a VPN configuration QR code on-device. No images or video are saved or transmitted.

## 3. Third-Party Services
- When you manually connect to a server or run optional Diagnostics / Speed Test, network requests are sent directly to your configured server or public connectivity test endpoints (`gstatic.com`, `cloudflare.com`, `ipwho.is` / `ipinfo.io` solely to display your verified exit Country & City).
- SourcVPN contains **no advertising SDKs, no analytics trackers, and no third-party telemetry**.

## 4. Data Deletion
All stored configurations and settings reside locally on your device. You can delete individual subscriptions/servers inside the app or clear all data at any time by clearing app storage or uninstalling SourcVPN.

## 5. Contact
For privacy questions or support, please contact the developer via the contact email listed on the Google Play Store listing.

---

# سیاست حفظ حریم خصوصی — SourcVPN

اپلیکیشن **SourcVPN** یک کلاینت مستقل مدیریت و اتصال VPN مبتنی بر هسته Xray-core است:

- **استفاده از `VpnService`:** سرویس VPN اندروید صرفاً برای ایجاد تونل رمزنگاری‌شده به سروری که خود کاربر وارد کرده استفاده می‌شود.
- **عدم ثبت لاگ (No-Logs):** هیچ اطلاعات شخصی، تاریخچه وب‌گردی، درخواست DNS، آی‌پی یا لیست برنامه‌های نصب‌شده به هیچ سروری ارسال یا ذخیره نمی‌شود.
- **ذخیره‌سازی کاملاً محلی:** تمام کانفیگ‌ها، تنظیمات مسیریابی و فهرست برنامه‌های Per-App VPN فقط روی حافظه خصوصی گوشی شما نگهداری می‌شوند.
- **دوربین:** صرفاً در صورت کلیک کاربر روی «اسکن QR» برای خواندن کد اشتراک به‌صورت آفلاین استفاده می‌شود.
- **بدون تبلیغات و ردیاب:** این اپلیکیشن فاقد هرگونه تبلیغات، ابزار ردیابی یا پرداخت درون‌برنامه‌ای است.
