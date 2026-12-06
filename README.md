# Goose Automations

I started this project because I wanted an Android automation app that I could use without hitting a limit or paying for a subscription. It is a native Kotlin app that runs its rules on the phone itself. The block library now has 20 triggers, 38 actions, 16 condition subjects and 10 comparisons.

## Current development build

- Create rules with multiple triggers, text conditions and actions.
- IF / ELSE branches, bounded non-blocking waits, local variables, numeric addition and reusable copied action groups.
- Action-path simulator and execution traces; home-screen pinned manual shortcuts, launcher widget and Quick Settings app tile.
- Trusted signals: SMS requires an approved number and notification triggers require an exact approved app package. Unknown sources are ignored. UK numbers are normalised before comparison.
- Exact, contains, starts with, ends with and regex matching.
- Numeric comparisons and device-state conditions for battery, connectivity, screen, lock, sound and time.
- Categorised block editor with Android app/contact pickers and only the parameters needed for the selected trigger/action.
- WhatsApp notification triggers and user-confirmed SMS, WhatsApp and email drafts, share sheet and dialler. No unattended third-party message sending.
- Screen on/off, unlock, power-saver and network events; media controls, ringtone and notification volume, torch, rotation, brightness mode, screen timeout, and settings handoffs.
- SMS, notification and charging events; manual action testing.
- Optional visible monitor for Bluetooth connections, Wi-Fi connectivity, battery percentage changes, app-open events and time of day. Start this from the app; time checks can be delayed by Android sleep modes. App-open events require Usage Access and are checked about every five seconds.
- Lock the screen, show a notification, change media volume, play/pause media and adjust brightness with permission. Launch an app by package name from the foreground; background launches require a notification tap because Android restricts unexpected activity starts.
- Edit, duplicate, enable, disable and delete rules, with local execution history.
- Import and export JSON. Imported rules are disabled until reviewed.
- Location entry/exit triggers using locally configured coordinates and radius. Start the separate location monitor after granting precise location permission. Readings are not stored, and location checks stop when the monitor stops.
- Optional Home, Back and Recents actions via a user-enabled accessibility service. It cannot read screen content or perform gestures. These actions only support local triggers, not SMS or notification rules.

## Updating Goose Automations

Use **Check for updates** in the app to open the official GitHub Releases page. Stable releases use the same private signing key and increasing version codes, so Android can install them over existing signed releases and retain local data. The ordinary CI debug APK is for development only and is not guaranteed to have the same signature between builds.

Before the first signed release, the repository owner must configure signing once using `tools/setup-release-signing.ps1` on a trusted PC, then run **Signed Android release** on main in GitHub Actions. Keep the key and password backed up privately; do not commit or rotate the key. An older debug APK signed by a different certificate may require one final migration: export automations, uninstall the debug APK, install the signed release, then import and reconfigure trusted sources and permissions. Subsequent signed versions install in place.

## First automation

1. Open the app and grant SMS permission and device admin screen-lock access.
2. Select **Set up SMS → lock**.
3. Enter a trusted sender's number, enable it and save.
4. Send a normal SMS containing exactly `.` from that number.
5. The phone should lock. Test a different message and sender as negative cases.

This is an early development build. The first physical-device test is still pending. The phone must have a normal screen lock configured. Device admin only requests the force-lock policy. Android limits background tasks and SMS permission availability, depending on the installer and device. On Samsung, set the app battery usage to Unrestricted and exclude it from sleeping apps if necessary.

## Build

Use Android Studio with Android SDK 35, JDK 17 and Gradle 8.9. Or run `gradle :app:assembleDebug` from the project root. GitHub Actions builds the debug APK when the project is updated.

The app has no Internet permission, advertising, or hard-coded personal phone numbers. Rules are cached in memory, system events are processed directly, and the app-open check only runs while a matching feature is enabled. Time triggers use Android's minute broadcast, not alarms. Trusted sender matching is not cryptographic authentication, so SMS is not suitable for sensitive operations beyond the explicitly selected local actions. Exported files omit trusted sources; review other block values and coordinates for private information before sharing.

## Visual blocks and AI-generated files

I want this to work like iOS Shortcuts. Triggers, conditions and actions are editable WHEN / IF / THEN blocks. You can import and export `.goose.json` files or build the same rules by hand. To generate a file using AI, copy the [public block library](block-library/README.md) link into ChatGPT or another AI, describe the rule and import the returned file. The app converts it into editable blocks. It never runs arbitrary scripts or invokes AI itself. Imported drafts are disabled and require local review and trusted-source selection.

## Roadmap

- More reliable scheduled times and additional device-specific blocks where Android permits them.
- Better condition editor, scheduling and device tests.
