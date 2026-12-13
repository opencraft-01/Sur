# Upcoming releases (PrimeBox)

`movies.json` drives the "Coming soon" rail and the release notifications.

## Fields

| field | meaning |
|---|---|
| `id` | stable slug, used as the notification id |
| `title` | film name |
| `releaseDate` | `YYYY-MM-DD` (IST) |
| `releaseTimeIST` | `HH:mm`, the moment the notification fires |
| `languages` | release languages |
| `imdb` | `tt...` id, filled when known |
| `poster` | full image URL (see below) |
| `posterFile` | file name inside `posters/` |
| `notify` | false to skip the notification for this title |

## Posters

Put each image in `posters/<id>.jpg`. The direct link is then

```
https://raw.githubusercontent.com/opencraft-01/Sur/upcoming/upcoming/posters/<id>.jpg
```

and `poster` in the JSON is set to exactly that. The app downloads each poster once
while it has a connection and keeps it on the device, so the notification still shows
the artwork when the phone is offline.
