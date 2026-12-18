# DXCBOOSTER (`dxcflix.optimizer.com`)

Non-root Android gaming booster built with Kotlin, Jetpack Compose, and Shizuku (UserService, uid 2000).

## Features

- **Boost Dashboard**: Live RAM, CPU, and battery temperature monitor (`SpecStrip`), one-tap **Boost All**, **Touch Speed** (Standard / High / Ultra), **RAM Optimizer** (App Whitelist, Deep force-stop / Gentle kill, optional preinstalled apps), **Performance Engine** (Balanced / High / Performance profiles), **Network Ping Stabilizer**, **Gaming Focus Tweaks**, **Quick Launch** dock (Free Fire, FF MAX, custom app), and **Reset to Default**.
- **Tools**: **Auto Game Session** (foreground `GameGuardService` + target games picker), **Render Resolution** scaling & **FPS Cap** (Android 13+), **AOT Compile Games**, **DNS** selector & live **Ping Test**, **Thermal Override** (with 43°C battery safety cutoff), and **Re-apply active boosts**.
- **Logs & Reporting**: Real-time color-coded shell log viewer with tag/error filters, clipboard copy, and **Report Log** (Email, Share, Copy, Save to Downloads).
- **Liquid Glass UI**: Real backdrop blur on Android 12+, AGSL edge refraction on Android 13+, and translucent glass fallback on Android 8–11.

## Shizuku Setup on Device

1. Install Shizuku and start it via Wireless Debugging (must be restarted after device reboot).
2. Open **DXC Booster** and tap the top-right status pill to grant Shizuku permission.

## Protected Apps

DXCBOOSTER, Shizuku, target games, Quick Launch apps, user-whitelisted apps, launcher, keyboard, VPN apps, `com.android.*`, and core Google services are never stopped or restricted.
