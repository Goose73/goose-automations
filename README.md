# Goose Automations

I started this project because I wanted an Android automation app that I could use without hitting a limit or paying for a subscription. It is a native Kotlin app that runs its rules on the phone itself.

## Current development build

- Create rules with multiple triggers, text conditions and actions.
- SMS triggers require an explicitly trusted phone number. UK numbers are normalised before comparison.
- Exact, contains, starts with, ends with and regex matching.
- SMS, notification and charging events; manual action testing.
- Optional visible monitor for Bluetooth connections, Wi-Fi connectivity, battery percentage changes, app-open events and time of day. Start this from the app; time checks can be delayed by Android sleep modes. App-open events require Usage Access and are checked about every five seconds.
- Lock the screen, show a notification, change media volume, play/pause media and adjust brightness with permission. Launch an app by package name from the foreground; background launches require a notification tap because Android restricts unexpected activity starts.
- Edit, duplicate, enable, disable and delete rules, with local execution history.
- Import and export JSON. Imported rules are disabled until reviewed.
- Location entry/exit triggers using locally configured coordinates and radius. Start the separate location monitor after granting precise location permission. Readings are not stored, and location checks stop when the monitor stops.
- Optional Home, Back and Recents actions via a user-enabled accessibility service. It cannot read screen content or perform gestures. These actions only support local triggers, not SMS or notification rules.

## First automation

1. Open the app and grant SMS permission and device admin screen-lock access.
2. Select **Set up SMS → lock**.
3. Enter a trusted sender's number, enable it and save.
4. Send a normal SMS containing exactly `.` from that number.
5. The phone should lock. Test a different message and sender as negative cases.

This is an early development build. The first physical-device test is still pending. The phone must have a normal screen lock configured. Device admin only requests the force-lock policy. Android limits background tasks and SMS permission availability, depending on the installer and device. On Samsung, set the app battery usage to Unrestricted and exclude it from sleeping apps if necessary.

## Build

Use Android Studio with Android SDK 35, JDK 17 and Gradle 8.9. Or run `gradle :app:assembleDebug` from the project root. GitHub Actions builds the debug APK when the project is updated.

The app has no Internet permission, external API, advertising, or hard-coded personal phone numbers. Trusted sender matching is not cryptographic authentication, so SMS is not suitable for sensitive operations beyond the explicitly selected local actions. Never publish exported rules containing personal numbers.

## Roadmap

- Numeric battery thresholds and more reliable scheduled times.
- More Android-supported settings and local interaction options.
- Better condition editor, scheduling and device tests.
- Optional local Ollama helper to draft rules for review, never required for normal automation.
