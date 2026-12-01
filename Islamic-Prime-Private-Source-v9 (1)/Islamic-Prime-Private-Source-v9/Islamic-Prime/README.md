# Islamic Prime Created by A Brothers — Android / Kotlin

## APK بنانے کا طریقہ
1. زپ کھولیں اور اس کے اندر کی تمام چیزیں (چھپے ہوئے `.github` فولڈر سمیت) اپنی ریپوزٹری کی روٹ میں اپلوڈ کریں۔
2. اگر ریپوزٹری میں پہلے سے کوئی workflow فائل ہے تو اسے حذف کریں یا اسے اس کی `.github/workflows/build-apk.yml` سے بدل دیں۔
3. Actions ٹیب میں **Build Islamic Prime APK → Run workflow** دبائیں۔
4. مکمل ہونے پر رن کے نیچے **Artifacts → Islamic-Hub-APK** سے APK ڈاؤن لوڈ کریں۔

## نوٹ
- workflow جان بوجھ کر Gradle 8.13 استعمال کرتا ہے۔ GitHub کا ڈیفالٹ Gradle 9.x اس Android پلگ اِن کے ساتھ ایرر دیتا ہے۔
- ریلیز اپڈیٹ کے لیے ریپوزٹری کے Secrets میں `ISLAMIC_HUB_KEYSTORE_BASE64` اور `ISLAMIC_HUB_KEYSTORE_PASSWORD` موجود ہونے چاہییں، ورنہ ہر بار نئی ٹیسٹ کلید بنتی ہے اور APK پرانی ایپ کو اپڈیٹ نہیں کرے گی۔
- آڈیو فائلیں بلڈ کے دوران `pack-audio.py` کے ذریعے خود بخود انکرپٹ ہو کر `vault` میں جاتی ہیں۔
