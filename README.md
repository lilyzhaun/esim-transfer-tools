# eSIM Transfer Tools

**SIM to eSIM on Android with LSPosed · Offline USB SIM card reader diagnostics**

Moving your number to a new phone? Use **eSIM Transfer** on the Android phone that holds your physical SIM to request an eSIM for the new device through Google Play services (GMS). Your carrier decides whether the line is eligible.

[Download the signed APK](https://github.com/lilyzhaun/esim-transfer-tools/releases) · [Build from source](#building) · [简体中文](README.zh-CN.md)

## What do you want to do?

- **Switch phones.** Have the receiving device's EID and IMEI ready. If the carrier returns an activation code, scan the QR code on the receiving device or enter the code manually.
- **Finish a pending transfer.** Open the original transfer in History to complete carrier verification or check its status when available. If the result is unclear, confirm it with your carrier before submitting another request.
- **Identify a SIM without a phone slot.** The source build can read the operator and the last digits of the ICCID through a USB CCID reader. This check works offline without LSPosed.

## How it works

The **official signed APK** shown below includes additional carrier support and can initiate a transfer from a USB reader. **Builds from this repository** use GMS for transfers from the phone's SIM. USB access in these builds is read-only.

![Official APK workflow, from SIM access through carrier verification to the transfer result](media/transfer-workflow-en.png)

## Transfer a SIM with LSPosed and Google Play services

The app runs on Android 13 or later and uses a Simplified Chinese interface. See [简体中文](README.zh-CN.md) for the button labels.

1. Enable **eSIM Transfer** in LSPosed, include **Google Play services** in the module scope, then reload Google Play services.
2. Open the app and check **Settings → Connection status**. Connect the service, then select the source SIM under **Transfer**.
3. Select a saved target or enter the receiving device's EID, IMEI and any other details your carrier requires. Check the device identifiers before you confirm: the carrier may deactivate the original SIM.
4. Complete the system identity check and any carrier verification. Follow the instructions in the transfer record to install the eSIM on the receiving device. Receiving download information alone does not confirm installation.

If the service connects but transfer is unavailable, check the Google Play services version and the message on the connection status screen. Compatibility depends on the GMS build, the devices and your carrier account.

## Read a SIM with a USB CCID reader (source build)

Connect one single-slot CCID reader to an Android device with USB Host (OTG) support and insert the SIM. Open **Transfer → USB reader**, start a read and grant USB access when Android prompts you. The reader supports short APDUs and T=0 TPDU exchange. It sends no authentication or write commands to the SIM and cannot submit a transfer.

## Records and privacy

Open a transfer record for its task log, or **Reader logs** for current and past card reads. Logs stay in app-private storage until you export them. **Keep detailed exports private.** They can contain full ICCIDs, IMSIs, device identifiers, credentials and raw card responses.

The miuix interface also supports saved devices, appearance settings and floating navigation.

## Source and licensing

Files in this repository are licensed under Apache-2.0 unless otherwise noted. Bundled components retain their respective terms; see `NOTICE.md` and the in-app license notices.

## Building

Clone this repository. Install JDK 21, Android SDK Platform 37, and Build Tools 36.0.0. Set `ANDROID_HOME` or configure `sdk.dir` in `local.properties`. The Gradle wrapper resolves dependencies from Google Maven and Maven Central.

```sh
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

APKs are written to `app/build/outputs/apk/`. Debug builds are signed with your local debug key; release builds require your own signing key to install. A locally signed APK cannot update an installation signed with a different key.
