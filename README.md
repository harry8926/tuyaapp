# TuyaApp ("Tuya Home")

Android app (Java, Android 10 and newer) for **Tuya Bluetooth Mesh** devices: lamps, wall switches, relays, plugs
curtain motors and sensors sold as "Tuya Smart / Smart Life", and for TVs, air conditioners and other infrared
appliances through a Tuya **IR hub**. It uses Tuya's official App SDK 5.1.0 and has the same look as SmartHomeApp.

Everything needed to build it is in this folder. No internet is used for building.

## 1. Build

    export JAVA_HOME=/home/harry/iot/deps/jdk-11
    cd /home/harry/iot/TuyaApp
    ./gradlew --offline assembleDebug

Result: `app/build/outputs/apk/debug/app-debug.apk`. Install it with `adb install -r app-debug.apk`.

Without Tuya keys (section 2) you can create an **account on the phone** and pair devices with the app's **own mesh keys** (section 9),
without internet. There is also **the demo**: a home with example devices, no account, no internet, no Bluetooth.

On another PC, copy this folder, a JDK 11 and the Android SDK (`/home/harry/iot/deps`), and set `sdk.dir` in `local.properties`.

The git repository also does not contain `voice-model/` (189 MB, section 10): copy that folder in as well.

The git repository does not contain `maven-repo/` (207 MB of libraries). After a `git clone`, either copy that folder in, or set
`useLocalRepo=false` in `gradle.properties` to download the libraries (needs internet).

## 2. Connect it to Tuya (once)

1. Create a developer account on https://platform.tuya.com
2. *App > App SDK > Create*: package name **com.iot.tuyaapp**.
3. Copy the **AppKey** and **AppSecret** into `local.properties` in this folder:

       appKey=...
       appSecret=...

   Never publish this file. If it does not exist, copy `local.properties.example`.
4. Download the **security library** (`security-algorithm...aar`) for your app from the platform and put it in `app/libs/`.
5. Register the **SHA-256** of the certificate that signs the APK on the platform. To show it:

       $JAVA_HOME/bin/keytool -list -v -keystore ~/.android/debug.keystore -storepass android | grep SHA256

   Each PC has its own debug certificate. To use one certificate everywhere, add these lines to `local.properties`:
   `keystore=`, `keystorePassword=`, `keyAlias=`, `keyPassword=`.
6. Build again.

Prices, according to the README of Tuya's SDK sample: the Development edition is free (up to 100 registered users,
1 million calls per month). The Official edition costs $5,000 for the first year, then $2,000 per year.

## 3. Use

1. Tap *Continue* on the start screen, then choose *Create account*. When you are signed in, *Continue* opens your home.
   An account needs only a user name and a password. It exists only on this phone and needs neither internet nor Tuya keys.
   **The password cannot be reset.**

   If the app was built with Tuya keys, the switch *Tuya account (needs internet)* offers accounts in Tuya's cloud too. They are
   needed for sensors, curtain motors and IR hubs. The app does not ask for the country, but Tuya needs it: it is taken from the
   SIM card or the phone's region. Another phone can sign in only if it has the same country.
   Accounts of the "Tuya Smart" / "Smart Life" apps do **not** work here: every SDK app has its own users. A device that is already in one of those apps must be removed there first.
2. Open a room, then tap a device type in the bar at the bottom, or swipe it up. The device is added at once, without a search.
3. Its **properties** open. Set the **device ID**: type it, tap *Choose from my Tuya home*, or tap *Pair a new device*.
   Without internet: *Pair with your own keys*.
   To pair, put the device in pairing mode (its light blinks fast) and tap it in the list.
4. Tap a tile to control the device. The round button on a tile switches it on or off. The pencil opens the properties.

| To do this | Do that |
|---|---|
| Add, move or delete rooms | On *My Home*, tap the pencil at the top. Then tap *Add room*, hold and drag a room, or select rooms and tap the waste bin |
| Turn everything on or off | *My Home* > *All on* / *All off*. For one room: the same buttons inside the room, or the three dots on its tile |
| Rename, recolour or delete a room | The three dots on its tile |
| Use a picture as room background | The three dots on its tile > *Room image*, then a picture stored on the phone. *Remove image*, or choosing a colour, brings the colour back |
| Move rooms or devices | Tap the hand icon at the top of *My Home* or of a room, then drag the tiles by their handle |
| Move or delete devices | In the room, hold and drag a device to move it. To delete, tap the pencil at the top, select devices and tap the waste bin |
| Control devices by voice, without internet | The microphone at the top of *My Home* or of a room, or menu > *Voice command* (section 10) |
| Change font size (4) or colour theme (6: five dark ones and White) | Menu > *Settings* |
| Get alarms while the app is closed | On from the first sign-in, also after a restart of the phone. Off: Menu > *Settings* > *Alarms in the background*. *OK* on the notification confirms the alarm |
| Lock the app with a PIN or fingerprint | Menu > *Settings* > *App lock*. Works without internet. *Forgot PIN?* signs you out |
| Share or back up rooms and devices | Menu > *Room info* (section 9) |
| Share or back up the own mesh keys | Menu > *Mesh keys* (section 9) |
| Read short instructions in the app | Menu > *Help* |

The logo at the top of the menu is `app/src/main/res/drawable/logo.xml`. To use your own picture, delete that file and put a
`logo.png` in the same folder.

A **red point** on a room, or next to the picture of a device, means a new alarm that you have not confirmed yet, for example a door that was
opened or a device that went offline. Confirm it on the *Alarms* page.

Buy devices that say **"Bluetooth Mesh"** or **"SIG Mesh"**. "Bluetooth" or "BLE" alone is a different kind and cannot be paired
with this app, except IR hubs; neither can Wi-Fi or Zigbee devices.

### TV, air conditioner and other infrared appliances

1. Add an **IR hub** (for example MHUB-YR-W-IR) to the room and pair it. Pairing uses **Bluetooth only**; no Wi-Fi password is
   needed. If a hub reports that it cannot work without Wi-Fi, the list says so and the app asks for the network.
2. Add *TV*, *Air conditioner*, *Set-top box*, *Projector*, *Fan*, *IR curtain* or *Other IR remote*. In its properties choose the
   hub and, for TV, air conditioner and IR curtain, the **brand**.
3. If the TV does not react, tap *Try the next code set*.
4. For everything else use *Learn a button*: point the original remote at the hub and press the key.

| | Brands |
|---|---|
| TV | 88 brands, 117 code sets (`assets/ir_codes.json`, from Flipper-IRDB, CC0) |
| Air conditioner | Midea / Coolix, Gree, LG (2 types), Daikin, Samsung, Mitsubishi Electric, TCL, Panasonic |
| IR curtain | Somfy, Hunter Douglas, Makita |

Infrared is one-way: the app shows what it sent last, not what the appliance really does.

### Curtain motor

*Curtain motor* is a curtain with its own Tuya motor: open, stop, close and a position slider. Tuya does not document whether
100 % means open or closed. If the app shows it the wrong way round, turn on *Reverse the position* in the properties.

## 4. What needs internet

| Works without internet | Needs internet |
|---|---|
| Building the app | Creating a Tuya account, signing in to it |
| The demo | Adding, renaming and removing devices of a Tuya account |
| Voice commands (section 10) | |
| An account on the phone; pairing and controlling devices with own keys (section 9) | |
| Switching mesh devices near the phone, after the home was loaded once | Loading the home the first time |
| Controlling a paired IR hub that is connected by Bluetooth | Pairing an IR hub |
| | Control from far away (also needs a Tuya Mesh gateway) |

## 5. Code

| Folder in `app/src/main/java/com/iot/tuyaapp` | Content |
|---|---|
| `tuya/` | everything that calls the Tuya SDK: start, account, home and mesh, pairing |
| `control/AllPower` | turns all devices of a room or of the home on or off |
| `tuya/TuyaBlePairing` | pairs IR hubs and gateways over Bluetooth |
| `ir/` | makes the infrared signals (`IrEncoder`) and sends them through the hub (`IrSender`) |
| `tuya/DpMapper` | translates Tuya's data points ("switch_1", "bright_value_v2") to the app's devices |
| `mesh/` | the app's own Bluetooth Mesh: keys, encryption, pairing, control, backup (section 9) |
| `demo/` | the same functions without real devices |
| `control/` | the interfaces both share; `Controllers` chooses Tuya or demo |
| `voice/` | voice commands: microphone, recognizer, understanding, sending (section 10). `com/k2fsa/` has the Java classes of the recognizer |
| `service/` | keeps the app running in the background, starts it with the phone |
| `data/`, `model/` | rooms, devices and alarms, stored on the phone |
| `ui/` | the screens |

The Tuya SDK is in `maven-repo/com/thingclips/smart/`; the main file is `thingsmart/5.1.0/thingsmart-5.1.0.aar`.

Tests (no phone needed): `./gradlew --offline testDebugUnitTest`

Demo on an x86 emulator: `./gradlew --offline assembleDebug -PnoNative` (Tuya has no x86 libraries). Do not install that APK on a real phone.

## 6. Limits

- **Never tried with real devices**: login, pairing, the IR hub and the curtain motor. The screens were tested in the demo only.
- IR hubs are controlled with the data points that other Tuya IR hubs use (see section 8). If MHUB-YR-W-IR uses different ones,
  the app says "This product does not support it".
- *All on* / *All off* switches lamps, wall switches, relays, plugs and air conditioners with a brand. TVs, projectors, fans and
  other remotes are left out: their power key only toggles, so *All off* could turn them on.
- The infrared data has no carrier frequency. Sony, RC5 and RC6 remotes do not use the usual 38 kHz, so those TVs may react
  only from nearby or not at all.
- Rooms, room colours and pictures, alarm limits and alarm history are kept on the phone only. They are not sent to Tuya.
- Lamps: on/off, brightness and warm/neutral/cold. There is no colour picker.
- Products of unknown kind are listed without controls.
- If an account has several Tuya homes, the app uses the first one.
- Alarms come only while the background service runs (or the app is open) and the phone reaches the devices: by Bluetooth nearby, or
  through the internet for devices of a Tuya account with a gateway. Out of reach of everything, no alarm comes.
- "Offline" is an alarm only when the device is missing for 20 seconds while others of the same kind (Tuya, or own keys) still answer. So a
  home with a single device gives no offline alarm.
- After a restart of the phone, Android allows the Bluetooth search only with the location permission "Allow all the time" (*Settings* has a
  button for it). Without it, open the app once. "Force stop" in Android's settings ends the service until the app is opened again.
- Some manufacturers stop background apps to save battery. Use *Do not let Android delay alarms* in *Settings*, and allow the app in the
  phone's own battery settings.
- While the phone sleeps, Android delays the app's timers, so "offline" alarms can come late.
- While no screen is open, devices with own keys are searched and asked less often (every 60 instead of 30 seconds) to save battery.

## 7. How the app talks to a device (Bluetooth protocol)

This section is about devices of a Tuya account; for own keys see section 9.

The protocol is **Bluetooth Mesh** (also called "SIG Mesh"), which runs on top of Bluetooth Low Energy (BLE).
The app never builds Bluetooth packets itself: it gives Tuya's SDK a small JSON text, and the SDK does the rest.

    app             {"20": true}                         data point (DP) 20 = lamp on/off
     |  publishDps()
    Tuya SDK        82 02 01 02                          mesh message
     |  encrypts it (AES-CCM, with the keys of your home)
    phone  --BLE-->  nearest mesh device  --mesh-->  target device
                     (passes messages on: "proxy")

### Bluetooth services

| Used for | Service | Phone writes to | Device answers on |
|---|---|---|---|
| Pairing a new device ("provisioning") | `1827` | `2ADB` | `2ADC` |
| Control and reports ("proxy") | `1828` | `2ADD` | `2ADE` |

Pairing gives the device an address and the encryption keys of your home. After that it only accepts messages from your home.

### Messages

A message is an operation code (opcode) followed by its data. There are two kinds:

| Kind | Opcodes | Used for |
|---|---|---|
| Standard Bluetooth Mesh | `82 02` on/off, `82 4C` brightness, `82 64` light warmth | the usual functions of lamps and switches |
| Tuya's own (vendor model `07D0 0004`) | `C9 D0 07` write, `CA D0 07` write without answer, `CD D0 07` report from the device | everything else: timers, power use, sensor values, light mode, and lamp DPs ending in `_v2` |

The SDK chooses the kind by product type and DP. The app does not need to know which one is used.

The data of a Tuya message is a counter (TID) followed by one or more DPs:

| DP number | Type | Length | Value |
|---|---|---|---|
| 1 byte | 1 byte: `01` on/off, `02` number, `03` text, `04` choice, `00` raw, `05` bits | 1 byte, **only** for types `00`, `03` and `05` | on/off and choice: 1 byte; number: 4 bytes, highest byte first |

### Example 1: switch a lamp on (standard message)

    App to SDK:        {"20": true}

    Phone -> lamp:     82 02 01 02
                       82 02   on/off, please confirm
                       01      on (00 = off)
                       02      counter; a repeated message with the same number is ignored

    Lamp -> phone:     82 04 01
                       82 04   on/off status
                       01      it is on

### Example 2: brightness 50 % and neutral light (standard messages)

    {"22": 500}        82 4C 00 80 07              brightness 0x8000 of 0xFFFF = 50 % (lowest byte first), counter 07
    {"23": 500}        82 64 A0 28 00 00 0A        warmth 0x28A0 = 10400, on a scale from 800 to 20000; colour shift 0; counter 0A

This is for lamps whose DPs are named `bright_value` and `temp_value`. Many newer lamps name them `bright_value_v2` and
`temp_value_v2`; for those the SDK sends the value unchanged in a Tuya message:

    {"22": 500}        C9 D0 07 01 16 02 00 00 01 F4      counter 01, DP 22 (hex 16), type number, value 500

In this example the product counts DP 22 up to 1000 and DP 23 from 0 to 1000. Other products use other numbers;
`DpMapper` reads them from the product's description.

### Example 3: switch-off timer of 60 seconds (Tuya message)

    App to SDK:        {"7": 60}

    Phone -> switch:   C9 D0 07 01 07 02 00 00 00 3C
                       C9 D0 07      Tuya write
                       01            counter
                       07            DP 7 (countdown_1)
                       02            type: number
                       00 00 00 3C   60

### Example 4: a sensor reports 23.5 °C (Tuya message)

    Sensor -> phone:   CD D0 07 05 00 01 02 00 00 00 EB
                       CD D0 07      Tuya report
                       05            counter
                       00            kind of report
                       01            DP 1 (va_temperature)
                       02            type: number
                       00 00 00 EB   235; the product's scale is 1, so 23.5

    SDK to app:        {"1": 235}

A report can hold several DPs. `CD D0 07 05 00 01 01 01 02 01 00` means: switch 1 is on, switch 2 is off.

### Where this is in the app

| Step | Code |
|---|---|
| Button to DPs | `DpMapper.power()`, `brightness()`, `colorTemp()`, ... |
| Send | `TuyaController.send()` calls `mesh.publishDps(nodeId, category, json, callback)` |
| Receive | `TuyaController.meshListener` > `report()` > `DpMapper.apply()` |
| Pairing | `TuyaPairing` |

The *Signal log* screen shows the JSON of every command and report. It cannot show the bytes, because the SDK does not pass them on.

Source of the bytes: the messages sent in examples 1 to 3 were made with the encoder inside SDK 5.1.0, and the reports in example 4
were read with its decoder, both run on a PC. The answer in example 1 follows the Bluetooth Mesh standard. Nothing here was recorded
from a real device. The DP numbers are examples; each product has its own.

## 8. How the app talks to an IR hub

The hub is not a mesh device. The phone keeps a Bluetooth connection to it while the app is open; if there is none, the SDK uses
the network. The app sends the whole infrared signal, so the hub needs no list of brands:

    brand + key  >  IrEncoder: lengths of light and pause in microseconds  >  IrCode: 16-bit numbers as Base64  >  data point

Two layouts of data points are supported; `DpMapper` recognises them by the codes in the product's description:

| | Layout A | Layout B |
|---|---|---|
| Send | DP 201 `ir_send`: `{"control":"send_ir","type":0,"head":"","key1":"1<Base64>"}` | DP 1 `control` = `study_key`, DP 13 = 0, DP 7 = the signal |
| Start / stop learning | DP 201: `{"control":"study"}` / `{"control":"study_exit"}` | DP 1 = `study` / `study_exit` |
| Learned signal | DP 202 `ir_study_code` | DP 2 |

Source: the open-source project [tinytuya](https://github.com/jasonacox/tinytuya), `Contrib/IRRemoteControlDevice.py`.
`IrEncoderTest` checks 55,440 signals against the C code of our own hub firmware, which was checked with the IRremoteESP8266 library.

## 9. Own mesh keys (no internet, no Tuya)

The app creates the keys of its own Bluetooth Mesh network: a network key and an application key, both random numbers. It gives them to
a device when it is paired. After that only phones with these keys can control the device.

- **Pair**: *Properties* of a lamp, wall switch, relay or plug > *Pair with your own keys*. The keys are created at the first pairing, or
  with menu > *Mesh keys* > *Create keys*.
- **Room info** (menu): all rooms (name, colour, order) and all devices (name, type, room, ID, alarm limits, remote settings). Not shared:
  on/off state, alarms, room pictures. Learned remote buttons are only in the file.
- **Mesh keys** (menu): only the keys. A phone needs both to show *and* control devices paired with own keys; the order does not matter.
  Devices of a Tuya account appear on the other phone too, but work only when it signs in to that account.
- Both pages offer the same:
- **Back up to a file**: Android asks for the place: phone storage, SD card or USB stick. Make a new backup after pairing a device.
- **Another phone**: *Show QR code* here, *Scan QR code* there. A home with many devices needs several codes.
- **Import**: from a file, with the camera, or from pictures of the codes. Rooms and devices that are missing are added; what is already there stays. Later changes are not sent: share again.

**Who may do it**: an export asks for the password of the signed-in user. A backup or QR code opens only with the user name *and* the
password of the person who made it. Whoever has both and the code can control the devices, and cannot be locked out again without
resetting the devices and pairing them with new keys.

### Limits

- **Never tried with real devices.** Tuya does not say whether its products accept keys of another app. Try one device first.
- Only the standard functions: on/off (also several switches in one device), brightness, warm/neutral/cold. No timers, power
  use, sensors, curtains or IR hubs: those need Tuya's own messages.
- The device proves nothing with a code during pairing, because it has no display. An attacker with special equipment nearby could
  interfere in these seconds.
- A device switched by hand shows its new state in the app after up to 30 seconds.
- The keys are in the app's private storage, not encrypted there. Removing the app deletes them.
- A deleted device that does not answer must be reset with its button.

### Format of a backup

`TMK1`, 16 bytes salt, 12 bytes nonce, then the compressed content in AES-256-GCM. The AES key is PBKDF2-HMAC-SHA256 with 200,000 rounds
of the user name in small letters, a line feed, and the password. A QR code holds `TMK1:id:number/count:` and a part of these bytes as Base64.

Every phone has its own address in the network and its own message counter, so a backup contains neither. The content is made by `KeyBackup.toBytes`: the keys, then `data/HomeShare`.

### Code and tests

`mesh/MeshCrypto`, `Provisioner` (pairing), `MeshNetwork` (messages), `KeyBackup` and `MeshKeys` have no Android calls. `MeshCryptoTest`
compares them with the sample data of the Bluetooth Mesh specification; `MeshNetworkTest` pairs and controls a simulated lamp, also with lost
packets. `MeshConnection`, `MeshScan`, `MeshPairing` and `MeshController` do the Bluetooth part. QR codes: `app/libs/zxing-core-3.0.1.jar`
(ZXing, Apache License 2.0).

## 10. Voice commands

Tap the microphone and speak; the app stops listening after one second of silence. Languages: English, Chinese, Spanish, Russian, Japanese
and Korean, chosen on the page. Recognition runs on the phone, and the recording is neither stored nor sent.

| Say | Effect |
|---|---|
| "Turn on the light in the living room" | by kind and room |
| "Turn off the coffee maker" | by the name of the device |
| "Set the lamp to 50%", "brighter", "darker" | brightness; brighter and darker are 20% steps |
| "Warm light", "neutral", "cold" | light colour |
| "Open the curtain", "close", "stop", "curtain to 40%" | curtains |
| "Set the air conditioner to 22 degrees", "warmer", "colder" | air conditioner |
| "Turn off everything", "... in the kitchen" | the same devices as *All off* |

- Inside a room, "the light" is the one in this room.
- When the app is not sure, or several devices could be meant, it shows what it understood and asks first.
- General words (lamp, bedroom, ...) work in all six languages, also when rooms have English names. Names of devices must be spoken as written.
- A TV has only one power key, so "turn off" sends that key and may turn it on.

### Files

| File | Content |
|---|---|
| `voice-model/assets/voice/encoder.int8.onnx`, `decoder.int8.onnx` | the speech model: Whisper base (OpenAI, MIT License), 160 MB |
| `voice-model/jniLibs/` | the engine: sherpa-onnx 1.12.20 (Apache License 2.0) with ONNX Runtime (MIT License) |
| `app/src/main/java/com/k2fsa/` | Java classes of sherpa-onnx. The Android package of sherpa-onnx is not used, because it needs Kotlin |
| `app/src/main/assets/voice/tokens.txt` | the word pieces of the model, in hexadecimal: with the normal file this engine version loses many Chinese, Japanese and Korean characters |

`voice-model/` is not in git: GitHub refuses files over 100 MB. To get it again, download `sherpa-onnx-whisper-base.tar.bz2` and
`sherpa-onnx-1.12.20.aar` from the releases of github.com/k2-fsa/sherpa-onnx, and take `base-encoder.int8.onnx`, `base-decoder.int8.onnx`,
`libsherpa-onnx-jni.so` and `libonnxruntime.so` out of them.

### Another language

Add a line to `VoiceLanguage` and a word list to `VoiceWords`. The model knows about 99 languages.

### Tests

`VoiceParserTest` checks the understanding with written sentences. Tried with 102 recordings of computer voices (17 per language), read by the
model on a PC. Never tried with real people or on a real phone; noise and distance will make it worse.

| | Right at once | Right after asking | Not understood | Wrong, but asks first |
|---|---|---|---|---|
| English | 14 | 2 | 0 | 1 |
| Chinese | 16 | 1 | 0 | 0 |
| Russian | 10 | 6 | 0 | 1 |
| Spanish | 10 | 3 | 4 | 0 |
| Japanese | 9 | 4 | 3 | 1 |
| Korean | 5 | 3 | 5 | 4 |

The understanding was improved with these same sentences, so expect lower numbers with others.
