# Synced

Control an Android TV / Google TV box from any Android phone or tablet: a remote, a touchpad with a real on-screen pointer, a keyboard, volume and media keys, and app shortcuts. It's lightweight (about 90 KB) and has no ads, accounts or cloud.

## Features

- **Remote:** a D-pad (hold OK to long-press), Back, Home, Menu and Power, volume and mute, and play/pause, previous, next, rewind and fast-forward. Arrows and volume repeat while held.
- **Touchpad:** shows a mouse pointer on the TV.
  - Drag to move, with acceleration
  - Tap to click, hold to long-press
  - Two fingers to scroll, two-finger tap to go back
  - Double-tap and hold to drag or swipe
- **Scroll wheel:** a ribbed strip beside the touchpad that scrolls wherever the pointer is, notch by notch with haptics. It works in TV apps that ignore mouse wheels, because each notch is sent as a gentle swipe. It can sit on the right or the left of the touchpad.
- **Keyboard:** the keyboard button on the Remote, Touchpad and Browser pages opens it. Live typing works in any language, including scripts TV remotes can't type. It also has arrows, backspace, Enter, and pasting your phone's clipboard onto the TV. While Synced is connected, the TV's own on-screen keyboard stays hidden, so it never pops up over what you're doing; your usual TV keyboard comes back as soon as Synced disconnects.
- **Browser:** full control of **[Verse](https://github.com/Epochiya/Verse)**, the private TV browser. Address and search bar, back, forward, reload, home, tabs, Shields, and answers to its redirect and pop-up warnings. Synced can install Verse on the TV for you; that's the only time Synced uses the internet.
- **Apps:** every TV app with its real name and banner. Tap to open it, or hold to pin it to the remote.
- **Phone volume buttons:** control the TV's volume.
- **Customize:** accent color, Midnight or AMOLED theme, pointer size (small to huge) and look (white or black arrow, ring or dot), pointer and scroll speed, natural scrolling, which side the scroll wheel is on, hiding the TV keyboard, haptics, live typing, keeping the screen awake, and whether to show media controls.
- **Phones, tablets and foldables:** wide screens show the remote and touchpad side by side.
- **Works on your phone's hotspot:** connect the TV to the hotspot and Synced finds it.

## Setup

1. On the TV: **Settings → Device Preferences → About**, then click **Build** 7 times.
2. **Developer options:** turn on **USB debugging** (and **Network debugging** if it's listed).
3. Install `Synced.apk` on your phone (see below) and open it. It searches your network, or you can tap the status bar to enter the TV's IP.
4. The TV asks **"Allow USB debugging?"** Tick **Always allow** and press **OK**. You only do this once per phone.

The first time it connects, Synced installs a tiny helper on the TV, **Synced pointer**. It draws the pointer and provides a keyboard that never shows itself, used only while Synced is connected.

To stop a phone from controlling the TV, go to **TV Settings → Developer options → Revoke debugging authorizations**.

## How it works

Synced uses Android's own debugging protocol (ADB) directly over your local network. A small ADB client is built into the app, so it needs no libraries.

- **Input:** on connect, the app starts `synced-server.jar` on the TV with `app_process`, running as the shell user. It injects real key, touch and scroll events, so everything works in every app.
- **Speed:** commands use one binary stream, and pointer moves are merged while a packet is in flight, so the cursor follows your finger with about 10–15 ms of delay on Wi-Fi.
- **Pointer:** the server tells the overlay app where to draw the pointer over loopback TCP (127.0.0.1). That never leaves the TV.

**Privacy:** nothing is sent anywhere except your TV. There's no analytics, crash reporting or internet access beyond your local network.

## Install

Download `Synced.apk` from the latest [Actions run](../../actions) and open it on your phone. You may need to allow installing from your browser or file manager.

## Build

The build doesn't use Gradle. It needs JDK 11+ and an Android SDK with `build-tools;34.0.0` and `platforms;android-35`.

```
./build.ps1
```

| Folder | What it is |
|---|---|
| `phone/` | The app |
| `server/` | The input server that runs on the TV |
| `tvcursor/` | The pointer overlay |

Set `SIGNING_KEYSTORE` and `SIGNING_PASS` to sign with your own key. Otherwise the build creates a throwaway debug key.

## Credits

Icons come from [Material Icons](https://fonts.google.com/icons) (Apache 2.0).
