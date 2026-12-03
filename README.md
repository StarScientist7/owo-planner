# OWO Planner

**A calm goal planner for Android. Plan short-term and long-term goals, break them into steps, keep your streaks alive, and collect keepsakes for your discipline.**

Part of the **OWO** family, alongside [OWO TIK](https://github.com/StarScientist7/owo-tik) and [OWO Volt](https://github.com/StarScientist7/owo-volt).

<p align="center">
  <img src="docs/screens/goals.png" width="36%"> &nbsp; <img src="docs/screens/keepsakes.png" width="36%">
</p>

## What it does

### 🎯 Short-term and long-term goals
Give a goal a title, a line on *why it matters*, and a target date (quick picks like *1 week* or *6 months*, or any date). It shows "12 days left" and turns clay-red when a goal goes overdue.

### ✅ Steps and progress rings
Break a goal into steps. Each tick fills the goal's ring. When you mark the goal complete, the ring turns gold and the goal moves to **Done**. Delete, complete and reopen all have an **UNDO**.

### 🔁 Repeating goals and streaks
Make a goal repeat **daily, weekly or monthly**. Its steps reset each new period, it never moves to Done, and it keeps a 🔥 streak. Miss a period and the streak starts again.

### 🪶 Keepsakes
20 fine-line keepsakes to collect, from **The Seed** (plant your first goal) to **Blaze** (a 30-day streak) and **Laurel** (finish 50 goals). Locked ones show how to earn them and how close you are. A new keepsake draws itself in gold the moment you earn it. Keepsakes are never taken away.

### 🎵 Gentle sounds
Soft wood and bell tones: a pencil tap when you tick a step, a marimba chime when a goal is done, a bell arpeggio for a new keepsake. They're synthesised from scratch by [`tools/make_sounds.py`](tools/make_sounds.py) (no recorded samples), stay quiet when the phone is on silent, and can be switched off in About.

### Also
- Asks your name on first launch and greets you by it (tap the greeting to change it)
- Follows the phone's light or dark mode: a warm paper theme by day, a soft night theme after dark
- No account. Your goals stay on your phone; the app only goes online to check for new versions and send anonymous usage counts (see [Privacy](#privacy))
- **Updates itself:** when a new version is out, it offers it in the app (no GitHub hunting)

## Install

1. Download the APK from **[Releases](../../releases)**. Android 10+.
2. Open it and allow installing from this source if Android asks.

## Build it yourself

Kotlin, no third-party libraries. JDK 17 + Android SDK 34:

```bash
./gradlew assembleDebug
```

## Privacy

Your goals, steps, streaks and keepsakes stay on your phone. No account, no ads, no location tracking.

To power the **♥ love tracker** in About (how many phones use OWO Planner right now, and ever), the app sends a few **anonymous** numbers to the OWO stats server (Google Firebase):

- a random ID made on first launch (not linked to your name, number, Google account or phone serial)
- once a day: the app version, your country (from the mobile network or SIM, not GPS), phone model, Android version, how many times you opened the app, and how many steps or goals you finished that day
- while the app is on screen: a tiny "I'm here" ping every minute (a few KB per hour)

Only the developer can read the daily numbers; other phones only see the two totals in the love tracker.

## Support OWO ♥

OWO apps are free, with no ads, made by one person in Uganda. If one of them made your day easier, a small tip helps keep them coming:

**MTN Mobile Money: 0780 449828**

(In the app: About → *Support OWO* copies the number and opens the MoMo menu for you.)

## Licence

Code: [GPL-3.0](LICENSE). Fonts: Noto Serif Display and Lato under the SIL Open Font Licence 1.1 (see [OFL.txt](app/src/main/assets/fonts/OFL.txt)).
