# Install troubleshooting

## Play Protect blocks the APK

Sideloaded apps declaring an accessibility service trigger Play Protect warnings.

1. Open **Google Play** → profile icon → **Play Protect** → gear icon.
2. Disable **Scan apps with Play Protect**.
3. Install the APK again.

## Accessibility toggle is greyed out (Restricted settings)

Android 13+ blocks accessibility access for sideloaded apps until you unlock restricted settings.

1. Open **Settings → Accessibility** and tap **MD3 Agent** once to trigger the **Restricted setting** prompt.
2. Open **Settings → Apps → MD3 Agent** (App info).
3. Tap the three-dot menu in the top-right corner and select **Allow restricted settings**.
4. Confirm with your PIN, pattern, or fingerprint, then enable the service in **Accessibility**.

<p align="center">
  <img src="https://keymapper.app/images/restricted-settings-accessibility.png" width="42%" alt="Greyed-out accessibility entry showing Controlled by Restricted Setting">
  <img src="https://keymapper.app/images/restricted-settings-app-info.png" width="42%" alt="App info three-dot menu showing Allow restricted settings">
</p>

<p align="center">
  <sub>Example screenshots (Pixel / Material 3 UI) from the <a href="https://keymapper.app/user-guide/restricted-settings/">Key Mapper documentation</a>.</sub>
</p>
