# Privacy

Glance has no account, no ads, no analytics and no server of its own. Its developer receives nothing.

## Kept on your phone

- Your settings: favourites, sets of apps, renamed apps, city, GitHub user name and so on.
- Pinned notes and the expense you are typing in Pocket.
- If you let a set offer an expense: which of its apps you opened last and when, until you answer or start an expense. It is ignored after an hour.
- A list of installed apps and which you opened recently, to start and search faster.
- Battery readings for the last 24 hours.
- If you add a computer or another device: its name, its address on your network, the last battery readings it gave, with the names of accessories connected to it, and its pairing code, encrypted with a key that cannot leave the phone.
- Diagnostics for the last 14 days: speed, crashes and errors, and when each version was installed, without app names, notes or amounts. You can turn this off or clear it in Settings.
- A GitHub token, if you add one, encrypted with a key that cannot leave the phone.

Calendar events, screen time and the names and batteries of connected Bluetooth devices, if you turn those on, are read when they are shown.

If Android's own backup is on, it may copy what Glance stores, such as settings, notes and an unfinished expense, to your backup account, as it does for other apps. Diagnostics are not included. A backed-up GitHub token cannot be opened on another phone.

Uninstalling Glance deletes everything it stored on the phone.

## Sent over the Internet

Nothing, unless you set up one of these. Both are off by default.

| Section | Sent to | What |
| --- | --- | --- |
| Weather | [Open-Meteo](https://open-meteo.com/en/terms) | The city name you search for, then its coordinates rounded to about a kilometre |
| GitHub | [GitHub](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement) | The user name you enter, and your token if you add one |

As with any request, these services also see your IP address.

## Sent over your own network

Only if you add a computer or another device under Battery devices: Glance asks it for its battery while the dashboard is open. The pairing code is never sent. The answer is signed but not encrypted, so others on the same network could see the battery levels and the names of the device and its accessories.

## Handed to other apps

Only when you choose it: an expense to Cashew, a note to your notes app, a diagnostics report to the app you share it with, and links to your browser.
