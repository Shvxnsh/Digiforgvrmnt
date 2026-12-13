# DigiLocker for iPhone

This SwiftUI beta targets iOS 16 or later. It uses the iPhone reference screens and the Android beta’s on-device document workflow. Imports are available under **Issued → Add document**. Use **Menu → Settings** to edit your profile or photo. Tap the portrait inside a document to open the profile card.

The iOS app has its own private document library. Use sample documents for a demonstration. **Settings → About** describes the demonstration profile badge and the app’s scope.

## Install from Windows with xtool

1. Check **Settings → General → About → iOS Version** on the iPhone 13. The build requires iOS 16 or later.
2. In administrator PowerShell, run \`wsl --install\` and restart if Windows asks. Open Ubuntu to finish its first-run setup. Check that \`wsl --list --verbose\` shows Ubuntu using version 2. [Microsoft WSL setup](https://learn.microsoft.com/en-us/windows/wsl/install)
3. In Windows, install \`usbipd-win\` with \`winget install --interactive --exact dorssel.usbipd-win\`. In Ubuntu, run \`sudo apt update\` and \`sudo apt install usbmuxd libimobiledevice-utils git\`. [Microsoft USB setup](https://learn.microsoft.com/en-us/windows/wsl/connect-usb)
4. Install the Swift Linux toolchain recommended for the xtool version you choose. Install xtool’s matching Linux AppImage in Ubuntu and get the compatible Xcode \`.xip\` from Apple’s developer downloads. [Swift Linux toolchains](https://www.swift.org/install/linux/) · [xtool prerequisites](https://xtool.sh/documentation/xtool/installation-linux/) · [Apple Developer downloads](https://developer.apple.com/download/all/?q=Xcode)
5. Run \`xtool setup\` in Ubuntu. Enter your Apple sign-in directly in xtool and give it the path to Xcode’s archive when it asks. A file in Windows Downloads is visible in Ubuntu under \`/mnt/c/Users/shiva/Downloads/\`. Verify the SDK with \`swift sdk list\` and look for \`darwin\`. [xtool setup](https://xtool.sh/documentation/xtool/installation-linux/)
6. Open an Ubuntu terminal. Connect the unlocked iPhone with a Lightning data cable. In Windows PowerShell, run \`usbipd list\` and find the iPhone’s bus ID. Run \`usbipd bind --busid <BUSID>\` once as administrator, then \`usbipd attach --wsl --busid <BUSID>\`. Tap **Trust** on the iPhone if prompted. Check **Ubuntu** with \`xtool devices\`. [Microsoft USB setup](https://learn.microsoft.com/en-us/windows/wsl/connect-usb)
7. Open the folder containing this README and \`xtool.yml\` from Ubuntu. Run the following to build, provision, sign, and install.

   \`\`\`sh
   xtool dev
   \`\`\`

8. If prompted, turn on **Settings → Privacy & Security → Developer Mode**. Restart and confirm on the iPhone. If you see **Untrusted Developer** on launch, trust your signing account under **Settings → General → VPN & Device Management**. Run \`xtool dev\` again if a prompt interrupted the install. [Apple Developer Mode](https://developer.apple.com/documentation/xcode/enabling-developer-mode-on-a-device) · [xtool build and install tutorial](https://xtool.sh/tutorials/xtool/first-app/)
9. Open DigiLocker from the Home Screen. Import a sample PDF, open it, tap the portrait, close the profile card, and relaunch the app to check persistence. Reuse the same source bundle ID and signing account for later in-place updates.

An unsigned IPA from the build check needs Apple provisioning and signing before installation. A free Personal Team provisioning profile expires after seven days. xtool’s free-account sign-in uses Apple private APIs. A paid developer account can use xtool’s API-key mode, and Xcode on a Mac is the supported Apple signing route. [Apple developer account limits](https://developer.apple.com/help/account/basics/about-your-developer-account) · [xtool sign-in modes](https://xtool.sh/documentation/xtool/installation-linux/)
