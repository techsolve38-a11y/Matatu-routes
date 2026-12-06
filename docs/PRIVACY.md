# Privacy and data protection

Designed to the Kenya Data Protection Act 2019 principles: lawfulness, purpose limitation, data
minimisation, storage limitation, and data-subject rights. **This is an engineering summary, not
legal advice.** Have the privacy notice reviewed before release, and decide whether registration
with the ODPC is required.

## Data inventory (device)
| Data | Purpose | Where | Retention |
|---|---|---|---|
| Current location (in memory) | Distance, ETA and alerts | RAM only | Journey duration |
| Destinations (name, coordinates, address) | Recents, saved places | Room | Until deleted by the user |
| Journey summaries and alert events | History | Room | Until deleted by the user |
| Breadcrumbs (≤ 1 point every 30 s) | Optional personal history | Room | **Off by default**; purged when older than 24 h (purge runs at app start) |
| Settings and audio choices | App behaviour | DataStore and Room | Until reset |
| Voice recordings | Custom alarm sound | App-private files | Until deleted by the user |

`android:allowBackup="false"`, and data extraction rules exclude everything, so nothing goes to cloud backup.

## Data that leaves the device
- **Google Places**: the search text and an approximate location bias, only while you search.
- **Google Routes**: the origin and destination, once per journey start.
- Nothing else. There are no analytics or advertising SDKs, and no crash reporter yet.

## User rights in the app
- Settings → Privacy: turn breadcrumbs on or off, delete history, **delete all data** (also stops any
  active journey and removes recordings and file permissions).
- Optional backend: `DELETE /v1/me` erases the account. Journey uploads cannot contain GPS tracks
  (the API rejects them).

## Permissions
| Permission | Required? | Why |
|---|---|---|
| Fine location | Yes | Core function |
| Notifications (Android 13+) | Yes | Alerts and the foreground-service notification |
| Background location | Optional | Geofence safety net only |
| Full-screen intent | Recommended | Alarm over the lock screen |
| Microphone | Optional | Only when recording a custom alarm sound |
