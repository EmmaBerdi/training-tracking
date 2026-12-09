# Plan import format

Everything needed to write a training plan the app can import. Hand this whole file to an AI
together with your plan (or your goals) and ask for the JSON.

**Importing:** in the app, open **Plan**, then **+ Plan** → **Plan aus JSON importieren**, and
choose the file, drop it in, or paste its content. The app checks the whole file and lists every
problem at once. If it is valid, you assign each `sessionType` to one of your activities, and the
plans are added next to the ones you already have. The same screen offers this guide and the
complete example below as downloads.

**Exporting:** the user menu's **Daten exportieren** → **Pläne als JSON** writes your plans in this
same format, so they can be imported again here or in another account. Photos and interval timers
are left out; everything else below comes along.

The rules are enforced by `frontend/src/state/planImport.ts`; if this document and that file ever
disagree, the code wins.

---

## Instructions for the AI

- Output **only the JSON**: no Markdown code fences, no comments, no explanations. JSON does not allow
  comments or trailing commas.
- Use **only the fields described below**. Leave out optional fields that don't apply rather than
  setting them to `null` or `""`.
- Values in `kind` and `type` must be **exactly** one of the listed lowercase codes.
- `sets`, `setsL` and `setsR` are **whole numbers** (`3`, not `"3"` or `3.0`).
- `reps` is **text** (`"8"`, `"6–8"`, `"45"`), at most 64 characters.
- Write names, notes and descriptions in the language the user writes in (the app itself is
  German).
- One entry in `days` is one workout plan (one training session). A weekly rotation of A/B/C days
  is three entries. Do not try to describe dates or a weekly schedule: plans are scheduled in the
  app's calendar, and unknown fields such as `schedule` are ignored.

---

## Structure

```
{
  warmup?: string[]          // optional
  days:    Day[]             // at least one
}

Day {
  short:        string       // required, ≤ 32 characters
  title:        string       // required, ≤ 255 characters
  sessionType?: string       // optional, ≤ 255 characters
  blocks:       Block[]      // required (may be empty, but should not be)
}

Block {
  kind: "huefte" | "skill" | "kraft" | "explosiv" | "core" | "ausdauer"   // required, unless ownKind
  ownKind?: { label: string, color: "#rrggbb" }   // instead of kind: one of the user's own kinds
  name:    string            // ≤ 255 characters, may be empty
  groups?: Group[]           // optional: supersets and circuits
  ex:      Exercise[]        // required
}

Group {
  id:       string           // required, ≤ 32 characters; exercises name it in `group`
  restSec?: integer 0–600    // optional: pause after each round, in seconds
}

Exercise {
  name:  string              // required, ≤ 255 characters
  type:  "kg" | "band" | "bw" | "sek" | "min" | "m" | "cm" | "kcal" | "interval"   // required
  reps:  string              // ≤ 64 characters (a plain number is also accepted); may be empty
  note?: string              // optional
  desc?: string              // optional
  warmupSets?: integer 0–10  // optional; only has an effect for kg, band and bw
  restSec?:    integer 0–600 // optional: rest timer after each set, in seconds
  steps?:      Step[]        // optional, at most 20: a planned progression
  step?:       integer       // optional: index of the step the exercise is at, 0 = first
  group?:      string        // optional: the id of the block's group it is in

  // either both sides together:
  sets:  integer 0–99        // required unless uni is true
  uni?:  false

  // or one side at a time:
  uni:   true
  setsL: integer 0–99        // required when uni is true
  setsR: integer 0–99        // required when uni is true
}

Step {
  name:    string            // ≤ 32 characters, e.g. "W1"
  sets?:   integer 0–99      // optional: replaces the exercise's sets during this step
  reps?:   string            // optional, ≤ 64: replaces the exercise's reps
  target?: string            // optional, ≤ 64: the value aimed for per set, e.g. "60"
  text?:   string            // optional, ≤ 500: a hint for this step
}
```

---

## Fields

### Top level

| Field | Required | Meaning |
|---|---|---|
| `warmup` | no | A list of warm-up items, one text each (e.g. `"5 min Rudergerät locker"`). The app keeps **one** warm-up list shared by all plans; on import, items it already has (ignoring case) are not added again. |
| `days` | yes | The workout plans, at least one. |

### Day (one workout plan)

| Field | Required | Meaning |
|---|---|---|
| `short` | yes | Short label on the tab strip, **≤ 32 characters**, e.g. `"Tag A"`, `"OK 1"`, `"Testtag 1"`. |
| `title` | yes | Full name shown as the heading, e.g. `"Unterkörper & Sprungkraft"`. |
| `sessionType` | no | The activity this plan belongs to, e.g. `"Kraft"`, `"Laufen"`, `"Bouldern"`. It is matched against the user's existing activities ignoring upper/lower case. If it doesn't match (or is missing), the user picks the activity during import. Use the same spelling for all days of the same activity. |
| `blocks` | yes | The sections of the workout, in order. |

### Block (a section of the workout)

| Field | Required | Meaning |
|---|---|---|
| `kind` | yes, unless `ownKind` | The block's category; it sets the block's colour. One of the codes below. |
| `ownKind` | no | Instead of `kind`: one of the user's own block kinds, as `{ "label": "Mobility", "color": "#44aa44" }`. It is matched against the user's kinds by label, ignoring upper/lower case; a kind the user doesn't have yet is created on import with that colour. Don't give `kind` as well. Leave it out when writing a new plan; it is for plans exported from the app. |
| `name` | yes | The block heading, e.g. `"Sprungtests"`, `"Hauptübungen"`. May be empty. |
| `groups` | no | Supersets and circuits: exercises done in turns, one set of each per round. Each group has an `id` that its exercises name in `group`, and an optional `restSec`, the pause after each round. |
| `ex` | yes | The exercises in this block, in order. |

A group needs **at least two exercises, directly after each other**, all with the **same number
of sets** (a `uni` exercise the same on both sides), and no `interval` exercise. An exercise can
name a group in `group` without it being listed in `groups`; it then has no rest after its rounds.

| `kind` | Use for |
|---|---|
| `huefte` | Hip work: mobility, activation, hip stability |
| `skill` | Technique and skill practice |
| `kraft` | Strength training |
| `explosiv` | Power: jumps, throws, sprints, plyometrics |
| `core` | Trunk / core |
| `ausdauer` | Endurance / conditioning |

### Exercise

| Field | Required | Meaning |
|---|---|---|
| `name` | yes | Exercise name. |
| `type` | yes | What the user logs for each set. One of the codes below. |
| `sets` | yes, unless `uni` is `true` | Number of sets, whole number 0–99. Each set becomes one button to log a value. |
| `uni` | no | `true` for exercises done **one side at a time** (single-leg, single-arm). The app then shows a row for the left and a row for the right side. Leave it out (or `false`) otherwise. |
| `setsL`, `setsR` | yes, when `uni` is `true` | Sets for the left and the right side, whole numbers 0–99. Usually the same. Do not give `sets` as well. |
| `reps` | yes | The target per set, as text. Shown on the card as `sets × reps · unit`. See the table below for what it means per `type`. Ranges like `"6–8"` are fine. An empty or missing one is accepted, as the app lets it be cleared, but give one when writing a plan. |
| `note` | no | A short cue shown directly under the sets: rest, tempo, intensity, what to record. E.g. `"2 min Pause, RPE 8"`. Keep it to one line. |
| `desc` | no | A longer how-to (execution, setup, common mistakes), shown behind the ⓘ button. Plain text, a few sentences. |
| `warmupSets` | no | Ramp-up sets before the working sets, whole number 0–10, per side. Only has an effect for `kg`, `band` and `bw`; leave it out for other types. They are logged separately and left out of statistics and records, so `sets` counts the working sets only. |
| `restSec` | no | A rest timer that starts after each set, in seconds, 0–600. An exercise in a group rests by its group's `restSec` instead. |
| `steps` | no | A planned progression, at most 20 steps, e.g. one per week. Each step has a `name` (≤ 32 characters, e.g. `"W1"`) and may replace the exercise's `sets` and `reps`, set a `target` value per set in the exercise's unit, and carry a short `text` hint. |
| `step` | no | Which step the exercise is at, counted from 0; only together with `steps`. |
| `group` | no | The `id` of the block's group this exercise is done in turns with. |

| `type` | The user logs per set | Shown as | `reps` means |
|---|---|---|---|
| `kg` | the weight used (and the reps done) | kg | target reps, e.g. `"8"` or `"6–8"` |
| `band` | the resistance band used (and the reps done) | Band | target reps |
| `bw` | the number of reps (bodyweight) | Wdh | target reps, e.g. `"10"` or `"max"` |
| `sek` | a duration in seconds | Sek | target seconds, e.g. `"45"` |
| `min` | a duration in minutes | Min | target minutes, e.g. `"20"` |
| `m` | a distance in metres | m | target distance or reps, e.g. `"400"` |
| `cm` | a distance or height in centimetres | cm | attempts per set, usually `"1"` |
| `kcal` | the calories of one round on a machine; the sets are summed per workout | kcal | target calories per set, e.g. `"15"` |
| `interval` | nothing per set, only how hard it felt; the exercise runs an interval timer | Intervall | not used, but must be given, e.g. `"1"`; `sets` is the number of rounds |

Choosing `type`: weighted lifts → `kg`; band exercises → `band`; push-ups, pull-ups, bodyweight
reps → `bw`; holds and planks → `sek`; runs or rides by time → `min`; by distance → `m`; jump tests
→ `cm`; calorie rounds on a rower or bike → `kcal`; work/rest intervals with beeps → `interval`.

---

## Limits that cause an import error

- Missing required field, or an empty text where text is required.
- `short` longer than 32 characters; `title`, `sessionType`, `name` longer than 255; `reps` longer
  than 64; `note` longer than 2000; `desc` longer than 20000; a `warmup` item longer than 500.
- `kind` or `type` not one of the listed codes; both `kind` and `ownKind` given; an `ownKind`
  without a `label` (≤ 64 characters) or a `color` other than `#rrggbb`.
- `sets` / `setsL` / `setsR` not a whole number from 0 to 99; `warmupSets` not one from 0 to 10;
  `restSec` not one from 0 to 600.
- `uni` anything other than `true` or `false`.
- More than 20 `steps`; a step's `name` longer than 32, `reps` or `target` longer than 64, `text`
  longer than 500; `step` without `steps`, or not one of their indexes.
- A group with fewer than two exercises, with exercises not directly after each other, with
  different numbers of sets, or with an `interval` exercise; a group `id` listed twice.
- `days` missing or empty; `blocks` or `ex` not a list; `warmup` not a list of texts.

Photos and interval timers can't be imported; add them in the app afterwards (an `interval`
exercise needs a timer chosen before it can run).

---

## Complete example

```json
{
  "warmup": [
    "5 min Rudergerät locker",
    "Hüftkreisen 10× je Seite",
    "Ausfallschritt mit Rotation 5× je Seite"
  ],
  "days": [
    {
      "short": "Tag A",
      "title": "Unterkörper & Sprungkraft",
      "sessionType": "Kraft",
      "blocks": [
        {
          "kind": "huefte",
          "name": "Hüfte aktivieren",
          "ex": [
            {
              "name": "Glute Bridge",
              "type": "bw",
              "sets": 2,
              "reps": "15",
              "note": "oben 2 s halten"
            }
          ]
        },
        {
          "kind": "explosiv",
          "name": "Sprünge",
          "ex": [
            {
              "name": "Countermovement-Jump",
              "type": "cm",
              "sets": 3,
              "reps": "1",
              "note": "Hände an der Hüfte, 60 s Pause, besten Wert notieren",
              "desc": "Aus dem Stand schnell in die Hocke gehen und maximal hoch springen. Hände bleiben die ganze Zeit an der Hüfte."
            }
          ]
        },
        {
          "kind": "kraft",
          "name": "Hauptübungen",
          "ex": [
            {
              "name": "Kniebeuge",
              "type": "kg",
              "sets": 4,
              "reps": "6–8",
              "note": "2 min Pause, RPE 8",
              "restSec": 120,
              "steps": [
                { "name": "W1", "reps": "8" },
                { "name": "W2", "reps": "6" },
                { "name": "W3", "sets": 5, "reps": "5" }
              ]
            },
            {
              "name": "Bulgarian Split Squat",
              "type": "kg",
              "uni": true,
              "setsL": 3,
              "setsR": 3,
              "reps": "8",
              "note": "Kurzhanteln, 90 s Pause"
            }
          ]
        },
        {
          "kind": "core",
          "name": "Rumpf",
          "ex": [
            {
              "name": "Plank",
              "type": "sek",
              "sets": 3,
              "reps": "45"
            },
            {
              "name": "Seitstütz",
              "type": "sek",
              "uni": true,
              "setsL": 2,
              "setsR": 2,
              "reps": "30"
            }
          ]
        }
      ]
    },
    {
      "short": "Lauf",
      "title": "Lockerer Dauerlauf",
      "sessionType": "Laufen",
      "blocks": [
        {
          "kind": "ausdauer",
          "name": "Lauf",
          "ex": [
            {
              "name": "Dauerlauf Zone 2",
              "type": "min",
              "sets": 1,
              "reps": "40",
              "note": "Puls unter 145"
            }
          ]
        }
      ]
    }
  ]
}
```

---

## Prompt to copy

> Below is the import format of my training app. Write my plan as JSON in exactly this format and
> output only the JSON. Follow every rule in the "Instructions for the AI" and "Limits" sections.
>
> My plan / my goals: …
>
> *(paste this document below)*
