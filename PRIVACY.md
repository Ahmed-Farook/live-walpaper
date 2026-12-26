# Privacy

Uphill has no ads and no tracking, and your tasks never pass through a server of ours. Nobody but you can see them through it.

- **Your tasks** are kept on your device. If backup is on in your Android phone's settings, Android includes them in its own backup, usually
  in your Google account, so that they can come back on a new phone. That is separate from syncing, and you can turn it off in those settings.
- **Syncing is off until you turn it on.** Then Uphill keeps a copy of your tasks with their notes and steps, your finished days and three settings
  (scene, scene light and tasks per day) in a hidden folder of your own Google Drive, and reads it on your other devices. It asks for the
  `drive.appdata` permission, which covers that folder only: it can't see your other files. It also shows you which
  Google account is in use. Nothing is sent to anyone else.
- **Google Calendar is off until you connect it**, separately from syncing. Then Uphill reads the events of your main calendar for
  today and tomorrow and shows their titles and times above your tasks. It asks for the `calendar.events.owned.readonly` permission,
  which can't change anything, and for your email address, to show which account is in use. It doesn't read descriptions, places or guests,
  only your own answer to an invitation, to leave out what you declined. The events are kept on that device alone: they are not in the synced copy,
  not on the wallpaper or widgets, and AI assistants don't get them. **Turn off** deletes them.
- **Uphill in your browser** keeps your tasks in that browser, on that device. They are not sent anywhere unless you
  turn on syncing, and then they go straight between your browser and your own Google Drive. To keep you signed in, a small program on
  the website passes your sign-in between your browser and Google. It never receives your tasks or events and stores nothing: the sign-in is kept
  in a cookie in your browser, one for syncing and one for the calendar, which turning each off deletes. Clearing the site's data in your browser removes your tasks from it.
- **AI assistants are off until you connect one**, on a computer only. Then that AI app can read and change your tasks when you ask it
  to, and what it reads goes to the company that makes it, under that company's privacy policy. Uphill itself sends nothing. To stop,
  press **Disconnect** in Uphill's Settings, or remove Uphill in the AI app.
- **To remove it all**, turn syncing off in Uphill's Settings on each device, then delete Uphill's hidden data in Google Drive under
  **Settings > Manage apps**, and its access in your Google account.
- **Updates**: Uphill asks GitHub whether a newer version is out. GitHub sees that request like any visit to its site.

Questions: open an issue at https://github.com/Ahmed-Farook/uphill/issues
