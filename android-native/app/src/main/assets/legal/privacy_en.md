Effective 22 December 2026.

Stone is a music and video player that runs on your device. This policy explains what data the app handles. "We" means the developer of Stone, based in Ecuador.

## Summary
- Stone has no accounts, no ads, and no trackers or analytics.
- We do not receive your library, playlists or history: they stay on your device.
- We do not sell or share personal information.
- Information only leaves the device when you turn on a feature that needs it (see "Features that use the internet").

## Data stored on your device
- Your library index: file name, title, artist, album, folder, duration and artwork of your songs and videos.
- Your playlists, favourites, recent playback history and play counts.
- Your settings: theme, language, equalizer, sleep timer, home shortcuts, colours, background photo and similar.
- Lyrics you save or import.
- From the connection with Arka (Gateway Hub): the activity log of the latest calls (time, tool, result; never arguments or answers), and the previous values of the tags, lyrics and covers that you or an assistant change, so the change can be undone.
- While Stone writes tags, lyrics or a cover into one of your files, it prepares the edited version as a temporary copy in its cache and keeps a temporary safety copy of the original file in its private storage, to put the file back as it was if the write is interrupted. Both are deleted as soon as the file is saved correctly (or after putting it back); if Stone closed midway, they are deleted or used to put the file back the next time it starts.
- When you save a backup over a file that already held something, Stone briefly keeps that earlier content in its cache to put it back if the write fails, and deletes it when done.
- The backup you ask for in Settings › Backup is saved only in the file you choose; Stone does not send it anywhere.
- In "Listen together", each phone keeps temporary copies of the group's songs in its cache. They are deleted when no longer needed and on leaving; if Stone was closed midway, the next time it opens.
This data lives in the app's private storage and is erased when you uninstall the app or clear its data in Android settings.

## Android permissions
- Music and videos (media read access): to find and play your files.
- Notifications and foreground service: for playback controls and, if you turn it on, to tell you about new files. The notice is created on the phone; we do not use server-sent notifications.
- Audio settings: for volume, the equalizer and sound modes.
- Modify system settings: only if you choose to set a song as your ringtone.
- All files access (optional, only if you grant it in Android): so tag edits do not ask for permission file by file. Stone does not use it to read other kinds of files.
- Bluetooth, nearby Wi-Fi devices and, up to Android 12, location: only for "Listen together", and Android asks for them when you use it. They are used to find nearby phones; Stone does not work out or store where you are.
- Internet: only for the features described below.
Stone edits or deletes files only when you ask, or when Arka's assistant asks with the IPC connection on; critical actions, such as deleting a playlist, ask for your confirmation on the phone.

## Listen together
If you use it, the nearby phones you admit receive, over Bluetooth or direct Wi-Fi and encrypted, your phone's name, the titles and artists in the queue and a temporary copy of those songs. They do not go through the internet or a server of ours. Nobody enters unless the host accepts after comparing a code. The connection is made by Nearby Connections, part of the phone's Google Play Services, with its own policy.

## Features that use the internet
- IPC connection with Gateway Hub (off by default). When on, only Arka (Gateway Hub), from the same developer and with the same signature, can read or control Stone, through Android's internal communication system: no server, port, relay or tokens. Each call is signed and expires after one minute. What Arka does with that data (for example, sending it to the AI model you choose in Arka) is governed by Arka's policy. You can turn the connection off at any time.
- Covers from a URL: when an assistant asks to use an image from the internet as a cover, Stone downloads it from that address.
- Automatic lyrics search: Stone sends the song's title, artist, album and duration to lrclib.net to find its lyrics. LRCLIB is a third-party service with its own policy.
- Lyrics browser: opens a search engine or lyrics site (Google, Letras.com, Genius or Musixmatch) inside Stone with the title and artist. Those sites may store cookies in the built-in browser and apply their own policies.
- Reports and suggestions: Stone prepares the report and you choose which app sends it. Nothing is sent automatically.
- Links (for example "Rate us"): open your browser on a third-party site, which applies its own policy.

## Children
Stone is not directed to children under 13 and we do not knowingly collect personal data from children.

## Your rights
- Ecuador: the Organic Law on Personal Data Protection grants you the rights of access, rectification and update, deletion, objection, portability and not to be subject to automated decisions.
- United States: state privacy laws, such as California's CCPA/CPRA, grant the rights to know, correct and delete your data, and not to be discriminated against for exercising them. We do not sell or share personal information.
Because we do not keep your data on our servers, you control it from the device: you can edit or delete it in the app or by clearing the app's data. For any request or question, use the contact channel.

## Security
The IPC connection only accepts Arka signed by the same developer, and each request carries an HMAC-SHA256 signature from a session that lives only in memory. No system is completely secure: turn the connection off when you do not use it.

## Changes
If this policy changes, we will publish the new version in the app with its effective date.

## Contact
github.com/SiriusMagic/Stone (Issues section).
