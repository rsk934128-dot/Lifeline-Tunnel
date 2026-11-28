<div align="center">

<img src="docs/images/hero_banner.jpg" alt="Lifeline Tunnel Hero Banner" width="100%" />

# 🛡️ Lifeline Tunnel

**Emergency Anti-Censorship VPN, Offline Mesh SOS, GSM SMS Tunneling & AI Vision Survival Hub**  
*ইন্টারনেট সেন্সরশিপ, নেটওয়ার্ক ব্ল্যাকআউট এবং জরুরি দুর্যোগ মোকাবিলায় একটি পূর্ণাঙ্গ অ্যান্ড্রয়েড লাইফলাইন সিস্টেম*

[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Android](https://img.shields.io/badge/Min%20SDK-24%20%7C%20Target%2036-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![GitHub Release](https://img.shields.io/badge/GitHub%20Actions-Auto%20APK%20Release-00FFCC?style=for-the-badge&logo=githubactions&logoColor=black)](.github/workflows/release-apk.yml)

</div>

---

## 🌐 পরিচিতি (Overview)

**Lifeline Tunnel** হলো Kotlin ও Jetpack Compose দিয়ে তৈরি একটি আধুনিক সাইবারপাঙ্ক-থিমড ইমার্জেন্সি কমিউনিকেশন ও সার্ভাইভাল অ্যান্ড্রয়েড অ্যাপ। ইন্টারনেট সংযোগ সীমিত হলে, মোবাইল ডেটা বন্ধ থাকলে, কিংবা প্রাকৃতিক দুর্যোগ ও ব্ল্যাকআউটের সময় নিরাপদ সংযোগ এবং জীবনরক্ষাকারী জরুরি যোগাযোগ বজায় রাখাই এই অ্যাপের মূল উদ্দেশ্য।

---

## 🚀 মূল ফিচারসমূহ (Core Capabilities)

### 1. 🔐 Anti-Censorship Split-Tunnel VPN (`LifelineVpnService`)
- **স্ট্যাটাস বার VPN Key (🔑):** প্রকৃত Android `VpnService` ব্যবহার করে সিস্টেম নোটিফিকেশন ও স্ট্যাটাস বারে সক্রিয় **Key (🔑)** ইন্ডিকেটর প্রদর্শন করে।
- **একুরেট স্প্লিট-টানেলিং:** `allowBypass()` এবং কাস্টম লোকাল রাউটিংয়ের মাধ্যমে VPN কানেক্ট থাকা অবস্থাতেও আপনার সাধারণ ইন্টারনেট নির্বিঘ্নে সচল থাকে।
- **মাল্টি-প্রোটোকল ও পেলোড সাপোর্ট:** WireGuard, OpenVPN ও DNS Tunnel প্রোটোকল, কাস্টম সার্ভার কনফিগারেশন, Payload Injector Rules, Zero-Knowledge Keys, Kill Switch এবং **Vico** লাইভ থ্রুপুট চার্ট।

---

### 2. 📡 Offline Bluetooth Mesh SOS & GSM SMS Tunneling

<div align="center">
<img src="docs/images/mesh_sos.jpg" alt="Offline Bluetooth Mesh and GSM SMS Tunneling" width="90%" />
</div>

- **Bluetooth Low Energy (BLE) মেশ নেটওয়ার্ক (`BluetoothMeshManager`):**
  - মোবাইল নেটওয়ার্ক বা ওয়াইফাই পুরোপুরি বন্ধ থাকলেও কাছাকাছি ডিভাইসে অফলাইন **SOS Beacon** ব্রডকাস্ট করে।
  - **লাইভ রাডার স্ক্যানার:** নিকটবর্তী ডিভাইসগুলোর সিগন্যাল, RSSI ও আনুমানিক দূরত্ব (মিটারে) রিয়েল-টাইমে শনাক্ত করে।
  - **অটো-রিলে (Multi-Hop Relay):** প্রাপ্ত জরুরি বার্তা স্বয়ংক্রিয়ভাবে আশেপাশের অন্যান্য ডিভাইসে ফরোয়ার্ড করে নেটওয়ার্কের পরিসর বাড়ায়।

- **GSM SMS টানেলিং ও ফুল-স্ক্রিন অ্যালার্ম (`SmsTunnelManager` & `SmsDistressReceiver`):**
  - ইন্টারনেট বা ডেটা ছাড়াই কেবল সিম কার্ডের GSM নেটওয়ার্ক ব্যবহার করে এনকোডেড SOS সংকেত (`LIFELINE_SOS|...`) পাঠায়।
  - ব্যাকগ্রাউন্ড `BroadcastReceiver` ইনকামিং ডিস্ট্রেস SMS শনাক্ত করা মাত্রই ডিভাইসে **সাইরেন, ভাইব্রেশন এবং ফুল-স্ক্রিন ইনকামিং কল অ্যালার্ম (`IncomingDistressCallModal`)** চালু করে।
  - এক ক্লিকে **Call Back**, ফিরতি **GSM Acknowledgment**, কিংবা **Bluetooth Mesh-এ রিলে** করার সুবিধা।

---

### 3. 👁️ AI Computer Vision Hazard Scanner (`AiVisionScreen` & `AiVisionEngine`)

<div align="center">
<img src="docs/images/ai_vision.jpg" alt="AI Computer Vision Hazard Scanner" width="90%" />
</div>

- **CameraX সাইবারপাঙ্ক HUD প্রিভিউ:** লেজার স্ক্যান লাইন, টার্গেট ক্রসহেয়ার, ফ্ল্যাশলাইট টর্চ এবং ফ্রন্ট/ব্যাক ক্যামেরা সুইচার।
- **অন-ডিভাইস অফলাইন বিপদ শনাক্তকরণ:** ইন্টারনেট ছাড়াই ক্যামেরার ফ্রেম বিশ্লেষণ করে আগুন/রক্তক্ষরণ (`CRITICAL`), ঘন ধোঁয়া ও দৃশ্যমানতাহীন অন্ধকার, ভাঙা দেয়াল/খোলা বৈদ্যুতিক তার (`CAUTION`), এবং নিরাপদ চলাচলের পথ (`SAFE`) শনাক্ত করে।
- **বাংলা ভয়েস গাইডেন্স (TTS):** শনাক্তকৃত বিপদ অনুযায়ী করণীয় নির্দেশাবলী বাংলায় অডিও ভয়েসের মাধ্যমে শুনিয়ে দেয়।
- **ডিপ Gemini AI ট্রায়াজ ও এক-ট্যাপ ব্রডকাস্ট:** ইন্টারনেট/VPN সচল থাকলে Gemini AI থেকে বিস্তারিত ফার্স্ট-এইড পরামর্শ নেওয়া যায় এবং সরাসরি Mesh ও SMS টানেলে সতর্কবার্তা পাঠানো যায়।

---

### 4. 🌐 Web Remote Control Portal & Live Screen Access (`LifelineRemoteService` & `docs/index.html`)
- **এম্বেডেড ওয়েব সার্ভার (`http://<phone-ip>:8765`) ও GitHub Pages ওয়েবসাইট (`docs/index.html`):** ফোনের সাথে একই Wi-Fi বা হটস্পটে থাকা যেকোনো ব্রাউজার (পিসি বা অন্য মোবাইল) থেকে অ্যাপ ও ডিভাইস রিমোটলি কন্ট্রোল করা যায়।
- **৬-ডিজিট পেয়ারিং PIN নিরাপত্তা:** প্রতিটি রিমোট সেশন ৬-ডিজিট পেয়ারিং PIN দিয়ে সুরক্ষিত, যা যেকোনো সময় রোটেট করা যায়।
- **সম্মতি-ভিত্তিক লাইভ স্ক্রিন অ্যাক্সেস (`MediaProjection`):** ব্যবহারকারীর অনুমতির ভিত্তিতে ফোনের লাইভ স্ক্রিন ওয়েব পোর্টালে দেখা, স্ন্যাপশট ডাউনলোড করা এবং যেকোনো সময় স্টপ করার সুবিধা।
- **রিমোট কমান্ড ও ব্যাকগ্রাউন্ড সার্ভিস:** ওয়েবসাইট থেকেই ফোনের অ্যালার্ম/সাইরেন বাজানো, স্ক্রিনে জরুরি মেসেজ পাঠানো, Mesh SOS, Radar Scan, GSM SMS পাঠানো, Kill Switch ও VPN কন্ট্রোল করা যায়—অ্যাপ মিনিমাইজ করা থাকলেও সার্ভিস চালু থাকে।

---

## 🛠️ টেক স্ট্যাক ও আর্কিটেকচার (Tech Stack)

| ক্যাটাগরি | প্রযুক্তি / লাইব্রেরি |
| :--- | :--- |
| **Language & UI** | Kotlin 2.2, Jetpack Compose, Material Design 3 |
| **Architecture** | MVVM (`ViewModel`, `StateFlow`, `collectAsStateWithLifecycle`) |
| **Database** | Room Database (KSP) — Servers, Payloads, Contacts, Tunnel Logs |
| **Networking & VPN** | Android `VpnService`, Retrofit, OkHttp, Moshi |
| **Camera & Vision** | CameraX (`camera2`, `core`, `lifecycle`, `view`), On-Device Pixel/Contrast Engine, Android `TextToSpeech` |
| **Offline Comms** | Android BLE Advertiser/Scanner (`BluetoothMeshManager`), `SmsManager` & `BroadcastReceiver` |
| **AI Integration** | Gemini API (`GeminiClient`) & Firebase AI Logic |
| **Charts & Testing** | Vico Charts, JUnit 4, Robolectric, Coroutines Test |

---

## 📦 GitHub থেকে APK রিলিজ ও ডাউনলোড (Release Guide)

এই রিপোজিটরিতে স্বয়ংক্রিয়ভাবে **Signed Release APK** বিল্ড ও পাবলিশ করার জন্য [`.github/workflows/release-apk.yml`](.github/workflows/release-apk.yml) কনফিগার করা আছে।

### ⚡ স্বয়ংক্রিয়ভাবে APK বিল্ড করার নিয়ম:
1. **GitHub Actions থেকে (ম্যানুয়াল):**
   - আপনার GitHub রিপোজিটরির **Actions** ট্যাবে যান।
   - বাম পাশ থেকে **Build & Release Android APK** নির্বাচন করুন।
   - **Run workflow** বাটনে ক্লিক করুন — কয়েক মিনিটের মধ্যেই **Releases** সেকশনে `Lifeline-Tunnel-v1.0.0.apk` যুক্ত হয়ে যাবে।
2. **ট্যাগ পুশ করে (অটোমেটিক):**
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```

### 🔑 ঐচ্ছিক GitHub Repository Secrets (প্রোডাকশন সাইনিং ও AI):
`Settings → Secrets and variables → Actions`-এ নিচের সিক্রেটগুলো যোগ করতে পারেন:

| Secret Name | বিবরণ |
| :--- | :--- |
| `SIGNING_KEYSTORE_BASE64` | আপনার রিলিজ `.jks` কীস্টোর (`upload` অ্যালিয়াস) এর Base64 |
| `STORE_PASSWORD` | কীস্টোর স্টোর পাসওয়ার্ড |
| `KEY_PASSWORD` | কী পাসওয়ার্ড |
| `GEMINI_API_KEY` | ডিপ AI অ্যাসিস্ট্যান্ট ও ভিশন ট্রায়াজের জন্য Gemini API Key |
| `GOOGLE_SERVICES_JSON_BASE64` | *(ঐচ্ছিক)* `app/google-services.json` এর Base64 |

> **নোট:** কোনো সিক্রেট সেট না করা থাকলেও GitHub Actions স্বয়ংক্রিয়ভাবে একটি টেম্পোরারি সাইনিং কী তৈরি করে ইনস্টলেবল রিলিজ APK বিল্ড ও পাবলিশ করবে।

---

## 🔧 লোকাল বিল্ড ও টেস্ট (Local Development)

```bash
# ইউনিট ও রোবোলেক্ট্রিক টেস্ট চালান
gradle :app:testDebugUnitTest

# ডিবাগ APK বিল্ড করুন
gradle :app:assembleDebug
```

---

<div align="center">

**Built for Resilience • Engineered for Blackouts • Lifeline Tunnel**

</div>
