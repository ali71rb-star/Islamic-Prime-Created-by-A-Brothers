# Islamic Prime Created by A Brothers — Android / Kotlin

## APK بنانے کا طریقہ
1. زپ کھولیں اور اس کے اندر کی تمام چیزیں (چھپے ہوئے `.github` فولڈر سمیت) اپنی ریپوزٹری کی روٹ میں اپلوڈ کریں۔
2. ریپوزٹری میں پہلے سے موجود پرانی workflow فائل حذف کریں اور اس کی جگہ اس کی `.github/workflows/build-apk.yml` رکھیں۔
3. Actions ٹیب میں **Build Islamic Prime APK → Run workflow** دبائیں۔
4. مکمل ہونے پر رن کے نیچے **Artifacts → Islamic-Prime-APK** سے `Islamic-Prime.apk` ڈاؤن لوڈ کریں۔

## نوٹ
- workflow جان بوجھ کر Gradle 8.9 استعمال کرتا ہے۔ GitHub کا ڈیفالٹ Gradle 9.x اس Android پلگ اِن کے ساتھ ایرر دیتا ہے۔
- APK پر `signing/` فولڈر کی کلید سے دستخط ہوتے ہیں۔ اگر ریپوزٹری کے Secrets میں `ISLAMIC_HUB_KEYSTORE_BASE64` اور `ISLAMIC_HUB_KEYSTORE_PASSWORD` موجود ہوں تو وہ استعمال ہوتے ہیں۔
- آڈیو فائلیں بلڈ کے دوران خود بخود انکرپٹ ہو کر `vault` میں جاتی ہیں۔
