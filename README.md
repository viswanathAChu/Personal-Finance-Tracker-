# My Finance — Android MVP

A private, local-first Android personal finance app built with Kotlin, Jetpack Compose and Room.

## Included in this first build
- Dashboard with income, expenses, cash flow and account balances
- Add income and expense transactions
- Transaction history
- Accounts: bank, cash and UPI/payment labels
- Category budgets and progress
- Dark/light/system theme selection
- Local Room database persistence

## Build
1. Install Android Studio (Koala or newer) and JDK 17.
2. Open this folder in Android Studio.
3. Allow Gradle sync and install the Android SDK requested by the project.
4. Run the `app` configuration on an Android emulator or device.

The project targets Android 8.0+ (API 26) and compiles against API 35.

## Important MVP limitations
This is a working starter application, not the complete 12-module blueprint yet. Receipt OCR, EMI schedules, recurring bill automation, encrypted backup and AI assistant are planned next modules. No bank account is connected; balances are calculated from entries you manually record.

## Money handling
Amounts are stored as whole paise (`Long`) to avoid floating-point money calculations. Entered rupees are converted to paise.

## Build an APK automatically with GitHub Actions

This project includes a GitHub Actions workflow at `.github/workflows/android-apk.yml`.

1. Create a new GitHub repository.
2. Upload/push the contents of this project folder to the repository's `main` branch. Keep the `.github/workflows` folder.
3. Open the repository on GitHub and select **Actions**.
4. Choose **Build Android APK**. If it has not started automatically, select **Run workflow**.
5. Wait for the job to finish successfully.
6. Open the completed workflow run. Under **Artifacts**, download **MyFinance-debug-apk**.
7. Extract the downloaded artifact ZIP. It contains `app-debug.apk`.
8. Transfer `app-debug.apk` to your Android phone and tap it to install. Android may ask you to allow installs from that file manager/browser.

The workflow builds a debug APK and keeps the artifact for 14 days. It does not publish the app to Google Play. If the workflow fails, share the failed run's build log so the source can be fixed.
