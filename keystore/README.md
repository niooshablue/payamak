# کلید امضای اپلیکیشن پیامک (Release Signing Key)

سازنده: **علیرضا روحانی** — سایت: **alirezarouhani.ir**

## اطلاعات کلید (برای ذخیره‌سازی امن)

| مورد | مقدار |
|---|---|
| فایل Keystore | `keystore/payamak-release.jks` |
| نوع Keystore | PKCS12 |
| Alias | `payamak` |
| الگوریتم | RSA 2048 (SHA256withRSA) |
| اعتبار | ۱۰۹۵۰ روز (۳۰ سال) |
| Store Password | `Payamak-jOsiBhRb2ReruaCV_ztiS1g8` |
| Key Password | `Payamak-jOsiBhRb2ReruaCV_ztiS1g8` (همان Store Password) |

## مشخصات گواهی (Certificate Distinguished Name)

```
CN=Alireza Rouhani, OU=Payamak App, O=Alireza Rouhani, L=Tehran, ST=Tehran, C=IR, EMAILADDRESS=info@alirezarouhani.ir
```

## نکات مهم

- **این فایل را گم نکنید:** بدون همین keystore امکان انتشار به‌روزرسانی روی نسخه‌های قبلی در استورها وجود ندارد. یک نسخه پشتیبان خارج از مخزن (مثلاً در محلی امن/منبع ابری خصوصی) نگه دارید.
- رمزها در `keystore.properties` (ریشه مخزن) نیز ذخیره شده‌اند؛ بعد از خصوصی کردن مخزن این فایل‌ها امن هستند، ولی تا آن زمان مراقب عمومی بودن مخزن باشید.
- اگر خواستید رمز را عوض کنید: `keytool -storepasswd -keystore keystore/payamak-release.jks` و سپس `keystore.properties` را به‌روز کنید.

## بازسازی/مشاهده اثر انگشت

```bash
keytool -list -v -keystore keystore/payamak-release.jks -alias payamak
```
