# SOUND MASTER PRO — Professional Android Audio Tuner

โปรเจกต์ Android (Kotlin + Jetpack Compose + Material 3 + C++17 NDK DSP) สำหรับปรับแต่งเสียงระดับมืออาชีพ พร้อม GitHub Actions Workflow สำหรับ Build ไฟล์ Debug APK อัตโนมัติ

## ข้อจำกัดด้านเสียงของ Android (Hybrid Architecture)
- แอป Android ทั่วไปไม่สามารถดักจับและแก้ไขเสียงจากทุกแอปอื่นในเครื่องได้อย่างอิสระ
- **Built-in Audio Player** ประมวลผลผ่าน C++ Native DSP Engine (31-Band EQ, Bass Processor, Compressor, Limiter, Loudness Boost) ได้เต็มรูปแบบ
- **System AudioEffect** รองรับเฉพาะ Audio Session ที่ระบบและผู้ผลิตอุปกรณ์อนุญาต หากไม่รองรับจะแสดงสถานะ "ไม่รองรับบนอุปกรณ์นี้"
- ไม่มีการใช้ Accessibility Service หรือแอบบันทึกไมโครโฟน เพื่อหลีกเลี่ยงข้อจำกัดของระบบ

## โครงสร้างหลัก
- `.github/workflows/build-apk.yml` — GitHub Actions Build Debug APK
- `app/src/main/cpp/` — Native C++17 DSP (Biquad, 31-Band EQ, Compressor, Limiter, FFT, JNI Bridge)
- `app/src/main/java/com/soundmasterpro/` — Kotlin + Jetpack Compose + Material 3 UI

## วิธี Push ขึ้น GitHub และ Build APK
```bash
git init
git add .
git commit -m "Initial commit: Sound Master Pro"
git branch -M main
git remote add origin https://github.com/<USERNAME>/SoundMasterPro.git
git push -u origin main
```
จากนั้นไปที่แท็บ **Actions** บน GitHub → เลือก Workflow **Build SoundMasterPro APK** → ดาวน์โหลด Artifact ชื่อ **SoundMasterPro-debug-apk** (ไฟล์ `app/build/outputs/apk/debug/app-debug.apk`)

## การติดตั้งบน Android
1. แตกไฟล์ ZIP ของ Artifact เพื่อรับ `app-debug.apk`
2. คัดลอกไฟล์ลงเครื่อง Android และเปิดอนุญาต "ติดตั้งแอปจากแหล่งที่ไม่รู้จัก"
3. กดติดตั้งและเปิดแอป **Sound Master Pro**

> หมายเหตุ: Debug APK ใช้สำหรับทดสอบเท่านั้น หากต้องการเผยแพร่บน Play Store ให้สร้าง Release Signing ผ่าน GitHub Secrets
