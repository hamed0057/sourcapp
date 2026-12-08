'use strict';

const PRESETS = [
  // General
  { id: 'all_ir', titleFa: 'همه سایت‌های با پسوند .ir', category: 'عمومی و پرتکرار', domains: ['ir'] },
  // Banks & Payment
  { id: 'shaparak', titleFa: 'درگاه پرداخت شاپرک و شتاب', category: 'بانک‌ها و پرداخت', domains: ['shaparak.ir', 'sep.ir', 'behpardakht.com', 'bpm.shaparak.ir', 'sadadpsp.ir', 'pec.ir', 'asanpardakht.ir', 'zarinpal.com', 'zibal.ir', 'idpay.ir'] },
  { id: 'mellat', titleFa: 'بانک ملت', category: 'بانک‌ها و پرداخت', domains: ['bankmellat.ir', 'ebanking.bankmellat.ir'] },
  { id: 'melli', titleFa: 'بانک ملی و بام', category: 'بانک‌ها و پرداخت', domains: ['bmi.ir', 'baam.bmi.ir'] },
  { id: 'saderat', titleFa: 'بانک صادرات', category: 'بانک‌ها و پرداخت', domains: ['bsi.ir'] },
  { id: 'tejarat', titleFa: 'بانک تجارت', category: 'بانک‌ها و پرداخت', domains: ['tejaratbank.ir'] },
  { id: 'sepah', titleFa: 'بانک سپه', category: 'بانک‌ها و پرداخت', domains: ['banksepah.ir'] },
  { id: 'saman', titleFa: 'بانک سامان و بلوبانک', category: 'بانک‌ها و پرداخت', domains: ['sb24.ir', 'blubank.com', 'blubank.sb24.ir'] },
  { id: 'pasargad', titleFa: 'بانک پاسارگاد و ویپاد', category: 'بانک‌ها و پرداخت', domains: ['bpi.ir', 'wepod.ir'] },
  { id: 'keshavarzi', titleFa: 'بانک کشاورزی', category: 'بانک‌ها و پرداخت', domains: ['bki.ir'] },
  { id: 'maskan', titleFa: 'بانک مسکن', category: 'بانک‌ها و پرداخت', domains: ['bank-maskan.ir'] },
  { id: 'parsian', titleFa: 'بانک پارسیان', category: 'بانک‌ها و پرداخت', domains: ['parsian-bank.ir'] },
  { id: 'shahr', titleFa: 'بانک شهر', category: 'بانک‌ها و پرداخت', domains: ['shahr-bank.ir'] },
  { id: 'refah', titleFa: 'بانک رفاه', category: 'بانک‌ها و پرداخت', domains: ['refah-bank.ir'] },
  { id: 'resalat', titleFa: 'بانک رسالت', category: 'بانک‌ها و پرداخت', domains: ['rqbank.ir'] },
  { id: 'mehr', titleFa: 'بانک مهر ایران', category: 'بانک‌ها و پرداخت', domains: ['qmb.ir'] },
  // Services & Shopping
  { id: 'digikala', titleFa: 'دیجی‌کالا و دیجی‌پی', category: 'خدمات، خرید و سفر', domains: ['digikala.com', 'digistyle.com', 'mydigipay.com', 'fidibo.com'] },
  { id: 'snapp', titleFa: 'اسنپ و اسنپ‌فود', category: 'خدمات، خرید و سفر', domains: ['snapp.ir', 'snappfood.ir', 'snappmarket.com', 'snapp.express', 'snapptrip.com'] },
  { id: 'tapsi', titleFa: 'تپسی', category: 'خدمات، خرید و سفر', domains: ['tapsi.ir'] },
  { id: 'divar', titleFa: 'دیوار و شیپور', category: 'خدمات، خرید و سفر', domains: ['divar.ir', 'sheypoor.com'] },
  { id: 'torob', titleFa: 'ترب و ایمالز', category: 'خدمات، خرید و سفر', domains: ['torob.com', 'emalls.ir'] },
  { id: 'basalam', titleFa: 'باسلام و تکنولایف', category: 'خدمات، خرید و سفر', domains: ['basalam.com', 'technolife.ir'] },
  { id: 'alibaba', titleFa: 'علی‌بابا و مستربلیط', category: 'خدمات، خرید و سفر', domains: ['alibaba.ir', 'mrbilit.com', 'flightio.com'] },
  { id: 'neshan', titleFa: 'نشان و بلد', category: 'خدمات، خرید و سفر', domains: ['neshan.org', 'balad.ir'] },
  // Media & Crypto & Messengers
  { id: 'aparat', titleFa: 'آپارات و فیلیمو', category: 'رسانه و سرگرمی', domains: ['aparat.com', 'filimo.com', 'sabaidea.com'] },
  { id: 'namava', titleFa: 'نماوا و فیلم‌نت', category: 'رسانه و سرگرمی', domains: ['namava.ir', 'filmnet.ir'] },
  { id: 'varzesh3', titleFa: 'ورزش۳ و زومیت', category: 'رسانه و سرگرمی', domains: ['varzesh3.com', 'zoomit.ir', 'digiato.com'] },
  { id: 'nobitex', titleFa: 'صرافی نوبیتکس', category: 'صرافی و مالی', domains: ['nobitex.ir', 'nobitex.net'] },
  { id: 'wallex', titleFa: 'والکس و رمزینکس', category: 'صرافی و مالی', domains: ['wallex.ir', 'ramzinex.com', 'bitpin.ir', 'tabdeal.org'] },
  { id: 'eitaa', titleFa: 'ایتا، بله، روبیکا و سروش', category: 'پیام‌رسان و دولت', domains: ['eitaa.com', 'eitaa.ir', 'bale.ai', 'rubika.ir', 'splus.ir'] },
  { id: 'gov', titleFa: 'سامانه‌های دولتی (ثنا، سخا، من)', category: 'پیام‌رسان و دولت', domains: ['my.gov.ir', 'adliran.ir', 'sakha.epolice.ir', 'tamin.ir', 'tax.gov.ir'] },
  { id: 'operators', titleFa: 'همراه اول، ایرانسل و رایتل', category: 'پیام‌رسان و دولت', domains: ['mci.ir', 'irancell.ir', 'rightel.ir', 'shatel.ir'] }
];

function normalizeDomainInput(raw) {
  if (!raw || typeof raw !== 'string') return null;
  let cleaned = raw.trim().toLowerCase();
  if (!cleaned) return null;
  cleaned = cleaned.replace(/^https?:\/\//, '');
  cleaned = cleaned.split('/')[0].split('?')[0].split('#')[0];
  cleaned = cleaned.replace(/:\d+$/, '');
  cleaned = cleaned.replace(/^www\./, '').replace(/^\.+|\.+$/g, '');
  if (!cleaned || /\s/.test(cleaned)) return null;
  if (cleaned === 'ir') return 'ir';
  if (!/^[a-z0-9-]+(\.[a-z0-9-]+)+$/.test(cleaned)) return null;
  return cleaned;
}

function resolveXrayRoutingRules(settings) {
  const disabledSet = new Set(settings.disabledDirectPresetIds || []);
  const directDomains = new Set();
  const uncheckedIrProxyDomains = new Set();
  const irAllEnabled = !disabledSet.has('all_ir');

  for (const preset of PRESETS) {
    if (!disabledSet.has(preset.id)) {
      for (const d of preset.domains) {
        directDomains.add(`domain:${d}`);
      }
    } else if (irAllEnabled && preset.id !== 'all_ir') {
      for (const d of preset.domains) {
        if (d.endsWith('.ir')) {
          uncheckedIrProxyDomains.add(`domain:${d}`);
        }
      }
    }
  }

  for (const rawCustom of settings.customDirectDomains || []) {
    const norm = normalizeDomainInput(rawCustom);
    if (norm) {
      directDomains.add(`domain:${norm}`);
      uncheckedIrProxyDomains.delete(`domain:${norm}`);
    }
  }

  return {
    directDomains: Array.from(directDomains),
    uncheckedIrProxyDomains: Array.from(uncheckedIrProxyDomains)
  };
}

function enabledPresetCount(settings) {
  const disabledSet = new Set(settings.disabledDirectPresetIds || []);
  return PRESETS.filter((p) => !disabledSet.has(p.id)).length;
}

module.exports = {
  PRESETS,
  normalizeDomainInput,
  resolveXrayRoutingRules,
  enabledPresetCount
};
