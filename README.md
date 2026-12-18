# DXCBOOSTER — DXCFLIX STUDIO (Phase 1)

Non-root Android gaming booster, Shizuku aSHELL console, and Module Manager built with Kotlin, Jetpack Compose, and Shizuku UserService (`uid 2000`). All features are completely free and unlocked.

## Phase 1 Architecture

- **Core Application Engine (`CoreEngine`)**: Clean separation across UI, business logic, system services, and local storage.
- **Shizuku Integration (`ShizukuManager` + `ShellService`)**: Install/status detection, permission request flow, cancellable UserService execution (`IShellService.aidl`), honest Shell `UID 2000` vs Root `UID 0` reporting, and bilingual (English / Sinhala) Beginner Setup Guide.
- **aSHELL Terminal (`ShellEngine` + `ShellScriptValidator`)**: Command input, Execute, real remote process Stop/Cancel, live monospace output, history, saved snippets, copy/clear, plus two separate Liquid Glass import buttons:
  - **ADD SH FILE**: Android SAF `.sh` picker, file name/size, full script preview, static syntax & root-command validation (without execution), organized local library, and explicit confirmation before running.
  - **IMPORT MODULE**: Safe `.zip` inspection preventing Zip Slip path traversal and blocking `.dex`/`.jar`/`.so` binaries, `dxc-module.json` and `module.prop` parsing, compatibility report, action/script preview, and zero silent auto-execution.
- **Shizuku Next-Style Module Manager (`ModuleManager`)**: Installed modules list, Module Details, Enable/Disable, Start/Stop, Uninstall, live declared action switches wired directly to confirmed commands, persistent module settings, per-module logs, action history, and sandboxed local WebUI support for compatible modules.
- **Performance Engine (`Booster` + `Engine` + `RamCleaner`)**: Preserves Balanced / High / Performance profiles, Deep Force Stop (with protected-app exclusions & confirmation warning), Touch Speed, Network Stabilizer, Gaming Focus Tweaks, Quick Launch, Auto Game Session, and adds dynamic refresh-rate targets and per-game performance profiles.
- **Device Capability Engine (`DeviceCapabilityEngine`)**: Dynamically probes Manufacturer/Model, Android OS/API, CPU/SoC/clocks, GPU (EGL), RAM, storage, display resolution & supported refresh rates, battery & thermal status, Shizuku status, and a Supported vs Unsupported Feature matrix.
- **Permission Manager (`PermissionManager`)**: Live status and guided flows for Shizuku, Notifications (API 33+), Battery Optimization, and zero-permission Android SAF.

## Supported DXC Module Manifest (`dxc-module.json`)

```json
{
  "id": "dxc.example.helper",
  "name": "Example Shell Helper",
  "version": "1.0.0",
  "author": "DXCFLIX STUDIO",
  "description": "Applies supported Android shell commands via Shizuku.",
  "minApi": 26,
  "privilege": "shell",
  "permissions": ["shizuku_shell"],
  "enableCommand": "echo enabled",
  "disableCommand": "echo disabled",
  "startCommand": "echo started",
  "stopCommand": "echo stopped",
  "webUi": "webroot/index.html",
  "settings": [
    { "key": "TARGET_PKG", "label": "Target Package", "defaultValue": "com.dts.freefireth" }
  ],
  "actions": [
    {
      "id": "fast_anim",
      "title": "Fast Animations",
      "description": "Sets animator duration scale to 0.5",
      "type": "toggle",
      "commandOn": "settings put global animator_duration_scale 0.5",
      "commandOff": "settings put global animator_duration_scale 1.0"
    }
  ]
}
```
