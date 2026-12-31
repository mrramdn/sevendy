# Sevendy: how it works

Sevendy is an Android app for students. It keeps one schedule with the weekly classes, own events, exams and deadlines.
A message from the class group is copied into Sevendy, Claude reads it, and after a look by the user it changes that
schedule. What belongs to a course hangs on the same schedule: its tasks and their priority, the classes that were
missed, and the notes. Everything except reading a message works without internet, and there is no account.

This document is for whoever has to explain or change the code. It says what the parts promise each other, the rules in
words, and what happens at the edges. Names of files are given where a rule lives, so that it can be read next to the
code. The words of the screens are in quotes, in Indonesian, as the app shows them.

The examples use one week: Monday is 4 January 2027.

## 1. The parts of the repository

| Part | What it is |
|---|---|
| `core/` | All rules, in plain Kotlin. It gets data and gives data back: no files, no clock, no screen |
| `app/` | The Android app: screens, database, alarms, notifications, widget, the call to the server |
| `server/` | A small Go server that holds the key for the Claude API and asks Claude to read one message |

The packages of `app`:

- What the whole app shares: `SevendyApp` has the store, the time and the last answer of the server, and `ui` the
  blocks, choices and colours that more than one screen uses.
- What comes in and goes out: `intake` takes shared text, the clipboard and pictures, `net` makes the one request to the
  server and knows what its errors mean, `data` has the database, the preferences and the backup file.
- The screens: `sheet` reads a message, `main` has the four places "Beranda", "Jadwal", "Tugas" and "Catatan" and the
  start screen, `details` shows one entry ("rincian"), `form` writes or changes one, `course` is the page of one course,
  `note` the page of one note, `timetable` is "Jadwal kuliah", and `settings` is "Pengaturan" with the privacy policy
  and the licences.
- What works without a screen: `remind` has the alarms and notifications, `widget` the ones for the home screen, and
  `campus` finds out how far away the phone is.

Who may know what:

- `core` knows no Android, no database and no server. The time is always given to it. This is why its tests need nothing
  but Java, and why a rule about dates can be tried for any day.
- A rule that is in `core` is not written a second time in `app`. A screen asks `core` what a day looks like, which look
  an entry has and how it is worded.
- The form saves nothing. It gets a filled in form and gives one back. Who opened it decides what to do with it. In the
  sheet that is a changed row, in the details it is a write.
- The sheet decides nothing about dates or matches. It shows a `MessageSheet` from `core` and passes on the answers.
- Only `EventStore` writes entries and classes. Screens hand it a list of changes and it writes all of it or nothing.
- Every write makes `EventStore.version` go up. The agenda, the widget and the reminders follow that number, so no
  screen has to tell another one that something changed.
- The server knows nothing about the schedule of the user. It gets one message and gives back what is written in it.

Versions of the tools: Kotlin 2.0.21 for Java 17, built with JDK 21, Gradle 8.11.1 and the Android Gradle plugin 8.7.3.
The app is made for Android 15 (SDK 35) and runs from Android 8 (SDK 26). It uses Views with Material 1.14.0, no
Compose. The server needs Go 1.25 or newer, its image is built with 1.27, and it uses the Go library of Anthropic,
version 2. The versions of the libraries are in `gradle/libs.versions.toml` and `server/go.mod`.

The address of the server is built into the app with `-Psevendy.server=https://...`. Without it the address is one that
cannot exist (`https://sevendy.invalid`): everything works then except reading. An address with plain `http` works in
the debug build only, for a server on the laptop.

## 2. From a message to an entry

Three have a part in it, and each does what it is good at:

- Claude reports what is written. "Besok" comes back as "tomorrow", "Jumat" as "friday". Claude never works out a date
  and never corrects one. When a message says "Jumat 9 Januari" and that day is a Saturday, both arrive as written.
- The phone turns the words into dates and looks for the entry that is meant, with fixed rules. The same message on the
  same day with the same schedule always gives the same result, and it can be tested without any AI. Where the words fit
  two days, the phone asks.
- The user looks at the result and taps the button. Nothing is saved before that, and nothing is ever saved silently.

The way of one message:

1. The user copies the message in WhatsApp, opens Sevendy and taps "Tempel pesan". WhatsApp has no Share for text (seen
   in 2.26.49.97), so the door for shared text is for other apps. A picture can be shared from WhatsApp, or picked with
   "Pilih foto".
2. The sheet opens over the chat. The text is cleaned of what WhatsApp adds (3.2). A picture is turned upright and made
   smaller.
3. When this very message was saved before, the sheet says so and stops here. No server is needed for that, except for a
   picture, whose text is only known after reading.
4. Without a consent the sheet asks "Boleh pesannya dibaca Claude?" and shows what will be sent. Nothing leaves the
   phone before "Setuju dan baca".
5. The app sends the text or the picture to the server. The server asks Claude and checks the answer.
6. `MessageSheet` in `core` makes one row for each thing in the answer: new, moved, completed, cancelled, already there,
   or a question.
7. The user answers the questions, changes or leaves out rows, and taps the button. Its words say what it does, such as
   "Pindahkan jadwal".
8. The store writes everything in one go. The sheet says "Tersimpan", when the first reminder comes, and offers
   "Urungkan".
9. The change of the store makes the agenda, the widget and the next alarm follow.

Claude can be wrong, so its answer is not taken on trust. With each field it gives the exact words it took it from. The
phone looks for those words in the message. If they are not there, or Claude says that it had to guess, the field gets
"Cek lagi harinya" (or "jamnya", "tempatnya" and so on) and a dashed line in the message. This does not hold up saving.
A link is taken from the message itself and never from the answer.

## 3. The rules

Everything in this chapter is in `core`. In the examples about dates the message was sent on Monday 4 January 2027,
unless they say otherwise.

### 3.1 Dates

`DateResolver` gets the words for a day and the day on which the message was sent. It gives one date or a question with
the dates to choose from. It never guesses.

| Words | What comes out | Why |
|---|---|---|
| "Jumat 9 Januari" | Asks 8 or 9 January | 9 January is a Saturday |
| "Rabu" | 6 January | The next one |
| "Senin", sent on a Monday | Asks 4 or 11 January | It can be today or next week |
| "Jumat ini" | 8 January | The next one |
| "Jumat depan" | Asks 8 or 15 January | Students use it for both |
| "Jumat minggu depan" | 15 January | The next calendar week, from Monday to Sunday |
| "besok", "lusa", "3 hari lagi" | 5, 6, 7 January | Counted from the day of sending |
| "besok Jumat" | Asks 5 or 8 January | Tomorrow is a Tuesday |
| "30 Desember" | 30 December 2026 | At most 60 days back, otherwise the next one |
| "31 Februari" | Asks, without dates to choose from | There is no such day |
| "5 Januari", sent on 28 December | 5 January 2027 | The next one |
| "Jumat 9 Januari 2026" | 9 January 2026 | The year is said, and that day was a Friday |
| "Selasa 5 Januari" | 5 January | Both agree |
| "tanggal 14" | 14 January | The next day with that number |
| "tanggal 2" | Asks 2 January or 2 February | That number passed at most 14 days ago |
| "tanggal 5 bulan depan" | 5 February | The month is said |
| "tanggal 31", sent on 20 February | 31 March | February has no such day |
| "minggu depan", without a day | Asks "Hari apa?" | Any day of that week fits |

These rows are tested one by one in `DateResolverTest`, in this order. Some less common ones:

- "Senin depan" is 11 January without a question, because the coming Monday is in the next calendar week already.
- "Jumat 2 minggu lagi" asks 15 or 22 January, and "Jumat bulan depan" asks "Hari apa?".
- "8 Januari 2026" asks 2026 or 2027, because in January many still write the old year. "Jumat 8 Januari 2026" is in
  2027, the only one of the two that is a Friday.
- "Minggu ini" stays in this calendar week, also when that day has passed. On a Wednesday "Senin minggu ini" is the day
  before yesterday.
- A weekday next to a date settles a doubt first. Only when it fits none of the dates is it a contradiction. The sheet
  then offers the written date and the closest day with that name, never one that has passed when the date is still to
  come. It says why: "Tanggal 9 Januari itu Sabtu, bukan Jumat."
- On a Sunday some people mean the week that begins tomorrow by "minggu ini", others the one that is ending. "Rabu
  minggu ini" is the coming Wednesday either way. "Rabu minggu depan" can then be two days, so the app asks.
- "H-1" and "sehari sebelumnya" give the day of the other event in the message and are counted back from there.
- The user is asked to look at the day again ("Cek lagi harinya") when it was counted from another event, when something
  new would be on a day before the message was sent, and for an hour before 05.00 with "malam" next to it: "Rabu jam 1
  malam" can be either night.

Hours come as "HH:MM". 24.00 becomes 23.59 of the same day, because 00.00 would land on the wrong date. A time that is
only words, such as "ba'da Isya", stays words and is never turned into an hour. When Claude is not sure about "jam 7"
and the message has no word such as "pagi" or "malam", the sheet asks "Jamnya 07.00 atau 19.00?". One of them is picked
already, so this question does not hold up saving.

### 3.2 Cleaning a copied message

`ChatText` takes away what WhatsApp adds, for two reasons: names and numbers of senders should not leave the phone, and
the header tells on which day a message was sent.

    [4/1 10.32] Budi: Guys, kelas *Basis Data* besok pindah ke Lab 3B
    [5/1 08.10] Rina: jamnya tetap ya

Two messages come out of this, without the brackets and the names. "Besok" in the first one counts from 4 January.

- These headers are known: `[4/1 10.32] Budi: `, `[04/01/27 10.32.15] Budi: `, `[1/4, 10:32 AM] Budi: ` and, from a
  computer, `[10.32, 4/1/2027] Budi: `. In a forwarded message with two headers in one line the last one counts.
- `1/4` can be 1 April or 4 January. With a full stop in the hour the day stands first, because no phone that writes the
  month first writes an hour like that. Otherwise the latest date that is not in the future counts.
- A header is at most six months old. "[11/1 08.00] Jarkom: Ruang 401", read on 4 January, is a line of a timetable.
- Signs for bold, italic and code go, invisible signs too, and several empty lines become one. An underscore in the
  middle of a link stays.
- With several messages in one text, each thing that was found counts from the message with the words for its day and
  most of its other words. When two are equal the later one counts, because it says what holds in the end.
- A name inside the message is not recognised and goes along. The screen that asks for the consent says that.

### 3.3 The day of sending

Words such as "besok" need the day on which the message was sent.

- With a header it is the day in the header, and the sheet does not mention it.
- Without a header it is today. When it matters for one of the rows, the sheet shows "Pesannya dikirim" with "Hari ini"
  picked, and "Kemarin" and "Tanggal lain" beside it. Text in a picture is treated like this too.
- At night the app asks first. "Besok" at 00.30 mostly means the day that has just begun, as people said it before going
  to sleep. When the header is from before 04.00, the sheet says "Dikirim lewat tengah malam. Dihitung dari hari apa?".
  When there is no header and the message is read before 04.00, it says "Sudah lewat tengah malam. Dihitung dari hari
  apa?". The button says "Pilih hari kirimnya dulu". When both days give the same rows, as for "Kamis ini", it does not
  ask and shows "Pesannya dikirim" as at any other hour.

A row that does not depend on it ("tanggal 20 Januari", a line of a timetable) never makes this question appear.

### 3.4 Finding the entry that is meant

"Kelas basdat besok pindah ke Lab 3B" has to find the class "Basis Data" of tomorrow. `EventMatcher` gives points for
everything that agrees:

| What is compared | Points |
|---|---|
| Name | 4 when every word of the message is found, 2 when some are. With another name the entry is out. A message that names no course is decided by the rest |
| Kind | 2 when it is the same, -1 when it is another one, 0 when one of them is an ordinary event |
| Words such as "kuis", "UTS", "laporan" | 1 when they agree, -1 when they do not |
| The old day | 3 when it fits the day of the entry or one that it was moved from, -3 when it does not |
| The old hour | 1 when it is the same, -1 when it is not |
| Over before the day of the message | -2 |

An entry with fewer than 3 points is not looked at. The one with the most points is taken without asking only when the
others have at least two points less, nothing about it disagrees, its name or its day speaks for it, and it is not over.
When the message names no course at all, any other entry in the list is a reason to ask. Otherwise the sheet asks "Yang
mana yang pindah?" or "Yang mana yang batal?" and lists them. "Bukan salah satunya" is always possible, because the
entry that is meant may not be in the schedule at all.

- Names may be shortened: "jarkom" is "Jaringan Komputer", "mobprog" is "Mobile Programming", "pemweb" is "Pemrograman
  Web", and "PM" is "Pemrograman Mobile". For a name of one word, one or two letters are not enough.
- "Lab Jarkom" and "Kelas praktikum Jarkom" are the practical of that course, "LEC Jarkom" and "Kelas Jarkom" are its
  lecture.
- "Basis Data" is not "Basis Data Lanjut", and "Tugas 2" is not "Tugas 1". Such an entry is offered but never taken
  without asking.
- Words that name nothing do not count as a name: "kelas", "kuliah", "pengganti", "batal", "zoom", "ruang" and so on.
  "Semua kelas Kamis libur" names nothing, so every class of that Thursday is offered, with "Semuanya" as a choice.
  "Semua kelas besok online" has that choice too, and then becomes a row for each class. A new hour has not, because one
  hour for all of them is hardly meant.
- Of a weekly class only the sessions on the day that is named are compared, otherwise only the next one. Without this
  every message would ask which of sixteen weeks is meant.
- Once the class of today is over, a message without a day can mean that one or the next. Both are compared, and the app
  asks.
- The day that an entry has now belongs in `old_date`. When what is cancelled has its day in `date` instead, the app
  moves it there. Otherwise "Selasa depan batal" would cancel the class of tomorrow.
- "Minggu depan basdat hari Kamis" can be about the class of next week, or about the one of tomorrow that goes to that
  Thursday. When the new day is in a week with a session of its own, the app asks which one is meant.
- "Over" does not hold for a deadline, because a deadline is often extended when it has just passed.
- "Kelas Selasa diganti Jumat", sent on Wednesday, can be about the class of yesterday that did not take place. When
  such an entry fits as well, the app asks.

Entries can be meant until three days after they are over, sessions of a class until six days after. "Pilih jadwal lain"
in the menu of a row shows all of those, and sessions up to 14 days ahead.

### 3.5 What a change does

A change keeps what the message does not mention.

- A new hour moves the end along, so a class keeps its length. "Mundur 30 menit" is counted from the day and the hour
  together, so 23.45 becomes 00.15 of the next day.
- The place is replaced only when it is another one. "R. 401" is "Ruang 401", and "3B" is "Lab 3B".
- A note is added below the one that is there. A new list of things to bring takes the place of the old one.
- A change of a cancelled entry makes it active again: it takes place after all.
- The day it comes from is remembered, for "Tadinya Senin 11" and to recognise the same news a second time.
- "Besok basdat kosong", read after "basdat besok diundur ke Kamis", is the same news once more: the class has left that
  day, and stays on Thursday. When it is off after all, "Pilih jadwalnya" cancels it.
- A class that goes back to its own day has the hour and the room of every week again, unless the message gives others.
  Those of the other day were announced for that day.
- "Diundur seminggu" counts from the day of the entry. When it was moved by just that distance already and the message
  does not name the old day, the app asks which day is meant instead of moving it twice.
- "Kelas Jumat pindah ke Rabu": when the Wednesday before that Friday has not passed yet, it can be that one or the one
  after it, and the app asks.
- "23.59 jadi jam 7 pagi" for a deadline: "Jam barunya bisa di hari yang sama atau besoknya." The app asks. "23.59 jadi
  jam 02.00" is the night that follows, without a question.
- "Kamis 23.59 jadi Kamis jam 7 pagi" names the day again, so it stays. Only "jadi Kamis jam 2" makes the app ask,
  because that can be the night before or after.
- "Diundur sejam" for an entry without an hour cannot be counted. The app asks "Jam barunya?", with "Pilih jam" and
  "Belum tahu". The last one keeps the words as they are.
- A message that is read once more changes nothing: an entry that has its news already stays as it is.

A cancelled entry is not deleted. It stays in its place, struck through, so that whoever looks at that day sees that
there is no class. A change of something that is not in the schedule becomes an entry of its own, with the remark "Yang
lama tidak ada di jadwalmu, jadi ini dicatat sebagai jadwal baru". A cancellation of something that is not there does
nothing, and the sheet says so.

### 3.6 When two entries are the same

Something new can be in the schedule already, for example when the lecturer sends a reminder. It is the same entry when
the kind of thing and the name agree as in 3.4, the day is the same, and no other hour is said.

- When the message adds something, such as the room, the entry is completed: "Yang baru: Ruang 305". The hours that are
  there stay, and another room or link takes the place of the old one. A note is added below the one that is there, and
  things to bring are put together.
- When it adds nothing, the row says "Sudah ada di jadwalmu" and saves nothing.
- When the entry was moved away from that day since, the message is old news. The row says that it is there already, or
  a late reminder would bring back the old day. A class keeps its own day in mind however often it moves, and any other
  entry only the last day it was moved from.
- With another hour than the entry has now, it is an entry of its own. It can be an old list, but one that takes the new
  hour back looks the same, and then "Sudah ada di jadwalmu" would make somebody miss a class.
- "Rapat kelas" names nothing and is therefore not the same as "Rapat himpunan" on that evening.

A note grows, so it can be searched again when it has more in it than the last time (6.11). What it said before is
known, also when that entry has another name or another day since, and a shift by an hour is not done twice. It is the
same note when the text that an entry came from has all the words of this item, and more than half of its lines are
still in the note. The first line does not count, because it can be the course. So the same words in another note are
news.

"Simpan juga" saves something new as an entry of its own after all. A change or a cancellation that is there already has
"Pilih jadwalnya" instead, because it can be meant for another entry. Another day or hour in the form of something new
is compared with the schedule again, but not after "Simpan juga". In the form of an entry that was found it changes that
entry, and does not make the item something else.

### 3.7 Once or for good

"Kelas basdat pindah ke Rabu" is about one session. "Mulai minggu depan basdat jadi Rabu" changes the class. Claude says
which one is written, and without such words it is one time.

- When a session of a class moves, the sheet and the form show "Kali ini saja" and "Seterusnya", so the user can decide
  otherwise. The choice is left out when only one of them makes sense. What was changed in the form counts for both. Of
  another day that is the day of the week. Another day of the week is for "Kali ini saja" the first one from the day in
  the message on, or from the day that was picked or typed. It counts from there however often the weekday is corrected.
- An entry for one day can get "Setiap minggu" in the form. It then begins on the day that the user chose, or else on
  the one in the message.
- For good counts from the day in the message ("mulai 18 Januari"). Without one it counts from the day of the session,
  or from the day of sending when that is later. When that day was asked and picked, it stays when the weekday is
  corrected: the class begins on the first such weekday from the picked day on.
- On another weekday it counts from the Monday of that week, so that the week has the class once and not twice.
- Sessions that something happened to before go along where they were like the class. One that was moved to another day
  keeps its day, hour and room, because those were announced for that day. A session for which there is no place left in
  the timetable goes, and "Urungkan" brings it back. One that was moved to a day before the change stays: "minggu depan
  dimajukan ke Jumat ini", and after that "mulai minggu depan Rabu".
- A class that is cancelled for good keeps its place in the timetable. All sessions that are left are marked "Batal", so
  the user can still see it, and bring one of them back.
- An exam or a deadline is never weekly, whatever the message says. A class that was made one for this time only is a
  class again for "Seterusnya", with the end that it had.

### 3.8 Several rows in one message

One message can have many things in it. Each becomes a row, in the order of the message. Three rules hold for all of
them:

1. What the user typed or answered holds after every other answer, until they take it back or choose another entry. The
   same last answers give the same rows, in whatever order they were given. There are two exceptions. What is typed
   while a row is something new also tells which entry it repeats, and another weekday counts from the last date that
   was typed.
2. What the sheet shows for a row is what is saved for it.
3. A message is about the schedule that its reader has. The entry of a row is looked up there, with the day and the hour
   that it has now. What the row says is then put on that entry as the rest of the message leaves it.

What follows from them:

- Changes and cancellations are worked out first and new things after that. When a message announces that a class moves
  and repeats it in a list below, the list finds the class on its new day and adds nothing.
- What changes a class for good is worked out before everything else, the earliest week first. After "mulai sekarang jam
  10" the session of next week is at 10.00 as well. An hour that the message or the form gives for that session stays:
  "minggu depan masih jam 8" is saved as 08.00, and the block says "Tetap seperti sekarang".
- Two rows about the same entry go on with each other, so "besok jam 10" and "besok di Lab 2" are both saved. In the
  store, in the title and on the button it is one change. When both say something about the same field, the second one
  holds, and only that one can clash.
- A distance counts once. "Besok mundur 30 menit, seterusnya juga" is half an hour in all, tomorrow as well.
- In the week in which a class goes to another weekday it is held once. A session of that week that the message moves,
  cancels or leaves on its day takes the place of the regular one. "Tapi minggu depan libur" names no day, so the class
  of that week is off on its new day.
- Only when no entry in the schedule fits clearly, it is looked up as the message leaves it: "Mulai sekarang Rabu. Rabu
  ini di Lab 2."
- "Diganti Kamis, jadi besok batal" cancels a day that the class has left, so it stays on Thursday. "1. Basis Data
  (batal)" can arrive as a class and its cancellation, and is cancelled then. "Minggu ini Kamis, minggu depan Jumat" is
  about two sessions.
- An answer about a day counts for every row that has the same question with the same options. A day from the calendar
  ("Tanggal lain") counts for that row only.
- Every answer works out all rows again from the start, so nothing is left over from an answer that was changed.
- Of the form of a row only the fields that were changed are kept. They are put on the row every time it is worked out,
  so they hold after every other answer, and everything else in the row goes on following the message and the schedule.
  A day that was not changed, for example, still counts from the day in "Pesannya dikirim".
- The answers stay with the item when another answer makes it something else: an entry that was found becomes something
  new after "Semester baru", or the other way round. Picking the same entry again keeps them too. For another session of
  the same class only the day is dropped. Picking any other entry, or "Bukan salah satunya", begins again without them.
- Something new that is over already is left out ("Sudah lewat, tidak disimpan"), and "Simpan juga" takes it in.
- When something in the schedule was changed elsewhere while the sheet was open, and with that what would be saved,
  nothing is saved yet. The rows are worked out again with the same answers, and the sheet says "Ada jadwal yang berubah
  barusan. Cek lagi sebelum disimpan." The same happens when this message was saved in another sheet in the meantime.

### 3.9 A whole timetable, and "Untuk semester yang mana?"

A photo of a timetable gives one weekly class for each line. Three weekly classes or more in one message are a whole
timetable. Whoever sends one while a term goes on had these classes all along, so they are held from the first day
of the term. A single new class is news, and begins on the day of sending or on the day that the message says.

Without a term, when it is over, or when it has no session left for one of the days, the lectures make a new term of 16
weeks. The period stands at the bottom of the sheet as "Masa kuliah" and can be changed there. When nobody said on which
day the lectures begin, the sheet adds "Ini masih perkiraan. Ketuk Ubah kalau tanggal kuliahmu beda."

A line without a day asks for it. A line without an hour is saved, but the user is asked to look at the time, because it
has no place in the week and its reminder comes at 07.00.

Halfway a term nobody can tell whether a new timetable belongs to this term or the next. The sheet asks "Untuk semester
yang mana?" when all of this is true:

- there are at least three lectures in the message;
- more than half of them are not in the timetable;
- it was sent at least 14 days after the first day of the old term, and not after its last day. In the first two weeks
  the user may still be filling in the timetable with a few photos.

"Semester ini" puts the classes beside the ones that are there. "Semester baru" asks for "Hari pertama kuliah". The old
classes then end on the day before, and the new term is 16 weeks long. An old class that would only have begun after
that day has nothing left and goes away. "Urungkan" brings everything back.

### 3.10 Clashes

Two entries clash when they are at the same time. The sheet and the form say so and never forbid it: "Bentrok dengan
Statistika, 09.20".

- Deadlines, entries without an hour, and what is cancelled or done do not clash.
- An exam does not clash with a class of the same course, because a quiz is mostly held in the class.
- Without an end an entry counts as two hours. When a clash rests on such a guess, it says "Mungkin bentrok".
- Of a weekly class from a message, a new one or one that changes for good, only the first week is compared. The
  sessions of the class itself do not count.
- In the form something weekly is only compared with other weekly entries, because an exam stands in the way of one week
  and not of a class.

### 3.11 The timetable

A weekly class has a weekday, hours, a place, and a first and a last day. Its sessions are not stored. They are worked
out each time the agenda is read. Only a session that something happened to gets a row in the database.

A session has a number of its own, worked out from the class and the day in the timetable:

    -(number of the class × 100,000 + days since 1 January 1970)

- It is below zero, so it is never the number of an ordinary entry.
- It is always the same, so a stored session takes the place of the one that is worked out.
- It keeps the day in the timetable, also after the session was moved. That is how "Tadinya Senin 11" and "Kembalikan ke
  jadwal biasa" know where it came from.

The term ("Masa kuliah") is not stored either. It is the span of the lectures that share the latest last day. Classes of
an earlier term stay as they are when classes for a next one are added.

- A lecture that is added by hand while a term goes on is held from its first day, like the others. Classes that
  somebody types in one after the other would each begin on another day otherwise, and the count of missed ones would be
  wrong.
- With another term, a class that began on the first day of the term keeps doing so. One that begins later keeps its own
  first day. A longer term gives back what a shorter one took away.
- That is a correction, and what was missed stays. It is another thing when a term has gone on for 14 days or more and
  the new period begins after its last day. Then it is the next one: the same classes are held once more, with numbers
  of their own, and the old ones stay with everything that was missed.
- A class that changed for good halfway is two parts with the same number, one after the other. "Jadwal kuliah" shows
  both, with "Mulai 18 Januari sampai 7 Maret".
- Changing a class in "Jadwal kuliah" corrects it from its first day. "Seterusnya" in the details or in a message
  changes it from that session on. The first is for a typing mistake, the second for news.

Weekly things that are no lecture, such as "Latihan futsal", go on for one year from the day they are added. The term
and the breaks do not touch them, because a training goes on between two terms. One that is made a lecture ends with the
term.

Breaks ("Libur dan minggu ujian") are days without lectures. The sessions of lectures on those days are not shown and
not reminded of. Exams and own events stay. A session that was changed and has both its old and its present day in a
break is hidden, not deleted: when the break was a mistake and is taken away, the session is there again. When its class
changes for good in the meantime, it goes along like any other session. A class that was moved out of a break to another
day stays in sight.

Every course has one of eight colours. A new course gets the one that is used the least, and classes of the same course
share one. An exam or a deadline gets the colour of the class whose name it has. A course that is not in the timetable
always gets the same colour, worked out from its name. What belongs to no course is grey.

### 3.12 Reminders

`Reminders` works out the moments, the app only shows them. "Kelas mingguan" is the switch in the settings.

| What | First reminder | Second reminder |
|---|---|---|
| Exam, own event, or a session of a class that was changed, with an hour | 19.00 the evening before | 1 hour before |
| Deadline with an hour | 19.00 the evening before | 4 hours before, but not before 07.00 |
| Deadline of high priority | 19.00 three evenings before, and 19.00 the evening before | as above |
| Deadline of low priority | 19.00 the evening before | none. When it is saved after that evening, only the one on the day |
| Any of these without an hour | 19.00 the evening before | 07.00, or 17.00 when saved later than 07.00 that day |
| Class or own weekly event as every week, with an hour | 15 minutes before | none |
| The same without an hour | 07.00, or 17.00 when saved later than 07.00 that day | none |
| Class as every week, while the campus is known | 1 hour before, if more than 3 km away | 15 minutes before |

- A deadline at 23.59 counts as midnight, so its reminder comes at 20.00. When it is saved after that moment, the
  reminder comes one hour before instead. When 07.00 is less than an hour before the deadline, there is only the one of
  the evening before.
- The last row needs "Kelas mingguan" to be on. A class that is online, so with a link or a place such as "Zoom", gets
  no reminder about the distance. An own weekly event gets none either, because nobody knows where the training is.
- Nothing comes for what is done, cancelled or over, nor for a moment that had passed when the entry was saved.
- Of several moments that passed while the phone was off, an entry shows only the last one.
- Two or more reminders for the evening before the same day are one notification. Opened, it has a line for each entry
  and ends with what to bring for all of them, each thing once: "Bawa laptop, KTM, dan kalkulator." Android cuts off
  what is too long, so after five entries, or two with large text, it says "dan 2 jadwal lagi" before that.
- A session that something happened to is no longer "as every week". It gets the reminders of a changed class, also when
  "Kelas mingguan" is off, because that news must not be missed.

How the app shows them (`remind`): there is one alarm, for the next moment of all. `ReminderWork.refresh` shows what
came due since the last time, takes away notifications that no longer hold, and sets the next alarm. It may run at any
moment and runs often: when the app starts, after each write, when a screen comes to the front, at the alarm, after the
phone or the app was restarted or updated, when the clock or the time zone changes, and after a change in the settings.

- Each of the two kinds of notification, "Pengingat malam sebelumnya" and "Pengingat di hari yang sama", remembers up to
  when it was shown. When the user switches one off, its reminders wait and the other kind does not come twice.
- A notification knows which version of an entry it was made for. When the entry was changed since, it goes. An evening
  notification that loses an entry is written again without a sound.
- It goes by itself when its last entry is over. A deadline has the button "Tandai selesai".
- On a locked screen that hides private notifications there is only "Ada pengingat jadwal".
- The alarm is exact. On Android 12 the user can forbid that, and then a reminder can be some minutes late.
- On phones of makers that stop apps in the background it is set as the alarm of an alarm clock (`setAlarmClock`). Seen
  on a Xiaomi with Android 17 and HyperOS 4, five seconds after Sevendy left the screen: an exact alarm waited until
  somebody opened the app, and this one came in the same second. An exact alarm in the morning, with the screen off and
  the app not frozen, was on time as well: it is the freezing that holds it back. The phone shows an alarm clock as its
  next alarm, and a tap on that opens the agenda.
- Such a phone freezes the app again five seconds after the alarm. So what is due is shown first, then the next alarm is
  set, and only then Sevendy looks how far away the campus is.

### 3.13 What is shown on which day

- Every entry stands on its day. One that moved to another day stands on the old day too, struck through, with "Pindah
  ke Jumat 8, 13.00". People still look at the old day.
- What is different is also written, because a colour alone says nothing to some people: "Tadinya Senin 11" on the new
  day, and "Tadinya 13.20, Ruang 401" for a class that only has another hour or room. When only its end is another one
  it is "Tadinya sampai 15.00", and a class that had no room was "tanpa ruang". It stands below how long it still takes,
  when that is there too. In "Minggu" there is no room for it, so there a screen reader says it.
- "Hari" shows the first seven days in full. After that, under "Selanjutnya", it has only what is not as every week,
  because the same classes over and over would hide the exams. Today and tomorrow are always there, if need be with
  "Tidak ada jadwal".
- What is over or done leaves "Hari". What began yesterday evening and still goes on stays. In "Minggu" and "Bulan"
  everything stays, in a quiet grey.
- A deadline that nobody ticked off is not over, however late it is. It keeps its full colour everywhere and says "Sudah
  lewat batas". In grey it would look like one that was handed in.
- An entry without an end is over after two hours, a deadline at its hour, and an entry without an hour or a cancelled
  one at midnight.
- For today "Hari" says "Mulai 48 menit lagi" with the first entry that is still to begin, "Selesai 28 menit lagi" with
  what is going on, and "Sedang berlangsung" when no end is known.
- In a month there is one word for each entry that is not as every week: "UTS", "UAS", "Kuis" or "Ujian", "Tugas",
  "Ganti" for a class, "Rapat", "Acara", "Batal" or "Pindah". Exams come first, then deadlines, classes and the rest.

Every entry has one of five looks. How they are painted is in 7.1.

- Unsure: only on the sheet, when something about it waits for an answer.
- Off: it is cancelled, or gone from this day.
- Past: it is over or done, or a class that was missed. An open deadline never is.
- Strong: an exam, a deadline, or a class that is not as every week.
- Quiet: everything else, so a class as every week or an own event.

The first one that fits counts: a cancelled exam is off and not strong.

### 3.14 The form

`EventForm` has the rules for what is typed. A title and a date are needed. Something weekly needs a weekday and a start
instead of a date. A link has to be a web address, and "https://" is added when it is missing. Everything else is
optional.

- An exam or a deadline cannot be weekly. The switch keeps its position for when the kind is changed back.
- Only a deadline has a priority: "Rendah", "Sedang" or "Tinggi". It begins with "Sedang", so nobody has to choose one.
- A deadline has no end. An end before the start is on the next day, and the form says "Selesai keesokan harinya."
- Another day or hour for a cancelled entry makes it active.
- A message can change an entry while its form is open. Only the fields that were changed in the form are written, and
  the others keep what the message brought. The day and the hours count as one field, because an old end makes no sense
  after a new start.

### 3.15 The wording

`Wording` and `SheetWording` make all sentences that depend on data. The names of days and months are written in the
code, so they are Indonesian on a phone in any language. Every screen has Indonesian as its language, because the
calendar and the clock of Material would follow the phone otherwise.

- A count of one is a word, "satu jadwal" or "satu jam", because "1 jadwal" looks like one word in this font. On a
  button it is left out.
- An hour is "13.20" and a range "13.20–15.00". For a screen reader the range is "13.20 sampai 15.00". A deadline is
  "paling telat 23.59".
- The year is there only when it is another one than this year. The term, the last day of something weekly and the day
  of the consent always have it: "4 Januari sampai 25 April 2027". In a list of tasks it has a line of its own below the
  day.
- Only when a form is about something that is there already its title names the kind: "Ubah tugas". So does its button
  to delete: "Hapus ujian".
- The title of the sheet counts what will be saved: "Ada 2 jadwal", "Satu jadwal pindah", "Ada 7 kelas mingguan", and
  "Ada 3 perubahan" for a mix. When all that is open is which entry is meant, the title asks that: "Yang mana yang
  pindah?" Any other question stands in its own block.
- The button says what it does: "Simpan 2 jadwal", "Pindahkan jadwal", "Tandai batal", "Ubah kelas", or "Tutup" when
  there is nothing to save.
- "Batal" is only used for an entry that does not take place, never for leaving a screen. That is "Tutup".

### 3.16 "Beranda"

`Agenda.home` puts the day together, from top to bottom:

- One large block: what is going on, or else what comes next. It is never a deadline, because that is no place to be.
  While it goes on it counts the minutes when there are 120 or less, and the part that is over has a darker shade. A
  time for which no end is known gets neither. What comes next has its hour in large letters, and its day when that is
  not today.
- Attached to it the rest of that day. When the next entry is tomorrow, that is the rest of tomorrow.
- "Perlu diingat": everything that is not as every week, and the deadlines, for the first seven days. When those are
  fewer than three, the ones after that fill it up to three. What is further away stands behind one row "Selanjutnya"
  that names the first two with their dates and opens in place. When only one would stand behind that row, it is shown
  instead. A deadline that nobody ticked off stays here for seven days after its hour.
- "Sudah lewat hari ini": what was held today.
- "Mata kuliah": every course with its classes (3.17), one square for each. The sentence above them says so, and that a
  missed one is marked on the page of the course. It goes when such a page was opened once with a class on it that can
  be marked, or when one was marked as missed.

A part without anything in it is left out. Only the first one always says something, if need be "Tidak ada jadwal", and
without a timetable "Mata kuliah" has a row that leads to it.

### 3.17 Who was there

- A class counts as attended as soon as it is over. The user only says when that was not so. Most students miss few
  classes, so this is the smaller job, and whoever never touches it has a count that is right all the same.
- Only a class of a course can be missed, from its start on: the lecture itself, a session that was moved, and a
  replacement that stands in the schedule on its own. An exam and an own event cannot.
- Cancelled classes count for nobody. So "2 dari 5 tidak masuk" are the missed ones out of all that were held so far.
- Courses are kept apart by their name. BINUS counts the lecture ("LEC") and the lab ("LAB") of a course apart, so the
  reading of a timetable puts "Praktikum" in front of the name of the lab, and they are counted apart here too.
- An entry of its own belongs to the lab when its title or its course says so: "Praktikum pengganti Basis Data", "Lab
  basdat". That comes first, because a message calls the course "Basis Data" for both. After that the exact name counts,
  and then the one of which the most words fit.
- The courses are those of the term that goes on that day, and between two terms those of the nearest one. So in the
  weeks of the exams the count is still there, also when somebody brings in the next timetable already. Two terms can
  share a few days; a class belongs to the one in which its middle lies. A class that is made up for after the last day
  still counts, until the next term begins.
- The page of a course is about the term of the class with which it was opened, because a course can be taken again.
- There is no limit in the app. How many classes somebody may miss is another number at every campus and for every
  course, and a wrong one would do more harm than none.
- A missed class keeps its place in the schedule in grey. It is a row in `event` like any other change, so it is undone
  with "Urungkan" and is in the backup.
- The mark goes when this one class gets another day or hour, because then it is held once more. It stays when the
  weekly class is corrected or changes for good, on whatever day of that week it then is, and also when the class goes
  back to what it is every week without another day or hour.

### 3.18 Tasks

- "Tugas" has every deadline: first the open ones by priority and then by date, then "Lewat batas" and "Selesai", each
  with the last one first. A cancelled one is in none of them.
- Every open deadline has the strong look, whatever its priority. The words "Prioritas tinggi" or "Prioritas rendah" say
  the rest. A colour for each priority would clash with the colours of the courses.
- A priority also moves the reminders (3.12). A message never sets one, because no message says how much something
  matters to the one who reads it.

### 3.19 Notes

- A note is a text with a course, or none ("Umum"), and a day. Its first line is the title. The day is that of the
  lecture it is about, or the one on which it was begun, and it does not change later.
- A course has one note a day, whether it is begun at the lecture, on the page of the course or on "Beranda". When it is
  there already, that one opens.
- Begun from the place "Catatan", a note belongs to the lecture that goes on or ended less than an hour ago. When there
  is none, or when that lecture has its note already, it belongs to "Umum", or nobody could begin a second one then.
- When a course gets another name, its notes go along, also when that happens on the sheet of a message. "Urungkan"
  takes both back.
- Searching finds a note when all words are in its text or in the name of its course, in any order and in any case.
- A note has at most 50,000 letters, which is more than twenty pages.

## 4. What is stored

Everything is on the phone. `allowBackup` is off and nothing goes along to another phone, so the backup file is the only
copy.

### 4.1 sevendy.db

Days are stored as "2027-01-08" and hours as "13:20", so that they can be sorted as text. Kinds and states are stored by
their name, lists and quotes as JSON. An hour or day that is not known is null, a text that is not known is empty.

`event`: one row for each entry of its own, and for each session of a class that something happened to.

| Column | What it is |
|---|---|
| `id` | From 1 up for an entry, below zero for a session (3.11) |
| `title`, `kind`, `course` | `kind` is CLASS, EXAM, DEADLINE, MEETING or OTHER |
| `date`, `start`, `end` | The day and the hours it has now |
| `time_words` | A time in words, such as "ba'da Isya", while there is no hour |
| `place`, `link`, `bring`, `note` | `bring` is a list |
| `message`, `quotes` | The message that brought it or changed it last, and the words that were used |
| `moved_from` | The day it was on before |
| `state` | ACTIVE, DONE for a deadline that was handed in, MISSED for a class without the user, or CANCELLED |
| `priority` | HIGH, MEDIUM or LOW. Everything that is no deadline has MEDIUM |
| `saved_at` | When the row was written last |

`event_change`: how an entry was before a message changed it: `old_date`, `old_start`, `old_place`, the `message` and
`quotes` it had until then, and `changed_at`. `event_id` is the entry it belongs to, and the rows go together with that
entry. An edit by hand makes no row here, because it is no news.

`weekly_class`: one row for each part of a weekly class. A class that changed for good has two rows with the same `id`,
so `id` and `first_day` together are the key.

- `first_day` and `last_day` are the days on which this part holds.
- `weekday`, `start`, `end` and `time_words` say when it is.
- `kind` is CLASS for a lecture and anything else for an own weekly event.
- `color` is 0 to 7, or null for what is no course.
- `name`, `place`, `link`, `bring`, `note` and `saved_at` are as for an entry. `message` is the one that changed it for
  good.
- `origin` is the message that brought the class. It stays when the class changes, and is only there to recognise that
  message when it comes again.

`class_break`: `first_day` and `last_day` of a break. Both days belong to it.

`note`: `id`, `text`, the name of the `course` (empty for none) and `date`.

### 4.2 Writing and undoing

- One save is one transaction, however many rows it has. Two writes never run at the same time.
- Each change carries the entry as the screen saw it. When the database has another version by then, for example because
  "Tandai selesai" was tapped on a notification, nothing is written and the caller hears it. The same goes for the
  timetable. A new entry has nothing to compare, so the sheet works out its rows once more before it saves.
- A stored session that is as every week again loses its row. It would otherwise stay behind as something special when
  the class changes later.
- A note is written like an entry, by itself. What somebody types is not a step to undo, but deleting a note is.
- "Urungkan" takes back the last write, and only while it is the last one. What it needs is kept in memory, so it is
  gone when Android ends the app. The line with that button stays for 8 seconds. After another write the app says "Tidak
  bisa diurungkan lagi, sudah ada perubahan lain."
- On a phone without free space nothing is written and an SQLException comes out. Everything stays as it was, and the
  next write works once there is room. The app says "Belum tersimpan. Ruang penyimpanan ponselmu penuh.", for a backup
  "Cadangan belum dipulihkan. Ruang penyimpanan ponselmu penuh.", and for "Hapus semua data" "Belum ada yang dihapus.
  Ruang penyimpanan ponselmu penuh."
- Restoring a backup can be undone. "Hapus semua data" cannot. It deletes the schedule before everything else, so when
  that fails the choices and the consent are still there as well.

### 4.3 Preferences

- `choices`: whether to remind of weekly classes, the "Biarkan mati" from 6.1, the name and position of the campus, and
  what the user has found once: the page of a course, its squares, the page "Widget". The hint for each of them goes
  then.
- `consent`: on which day the user allowed reading, and for which text. When that text changes, the app asks again.
- `install`: a random number for this installation, for the limits of the server. It says nothing about the user.
- `reminders`: up to when each kind of reminder was shown.

### 4.4 The backup file

"Simpan cadangan" writes one JSON file, `sevendy-2027-01-04.json`, to a place that the user picks. It has the entries
with their history, the weekly classes, the breaks and the notes. It is not encrypted, and the messages are in it. The
settings, the campus and the consent are not.

"Pulihkan dari cadangan" replaces everything, after a question that says what is in the file. A file of a newer Sevendy,
a file that is no backup and one that cannot be opened each have words of their own, and change nothing. Files over 10
MB are not read.

### 4.5 What is never stored

- Pictures. A shared one is copied to a temporary file to make it smaller. That file goes at once, and the small picture
  is only in memory.
- The answer of the server. The last one is kept in memory together with the text or picture it belongs to, so that a
  sheet that was closed by accident opens again without another reading. Both go when the consent is withdrawn.
- A message that was not saved.
- Where the phone is. Only the campus is stored.
- Anything of a message on the server. See 5.5.

A note stays on the phone. Only "Cari jadwal di catatan ini" sends one, and then only that one with the name of its
course (6.11).

## 5. The server

The server exists for one reason: the key for the Claude API must not be in the app, where anybody could take it out. It
has two addresses. `GET /health` answers `{"status":"ok"}` when it runs, also without a key. `POST /v1/read` reads one
message. How to run it is in `server/README.md`.

### 5.1 The request

One JSON object with either a text or a picture:

```json
{"install_id": "4b7e0a52-3c1d-4f0e-9a61", "text": "Guys, kelas basdat besok pindah ke Lab 3B"}
{"install_id": "4b7e0a52-3c1d-4f0e-9a61", "image": {"media_type": "image/jpeg", "data": "<base64>"}}
```

- `install_id` is the random number from 4.3: 8 to 64 letters, digits and dashes.
- `text` has at most 6,000 characters. An emoji counts as one, on the phone and on the server.
- `image` is JPEG, PNG, GIF or WebP. The server looks at the bytes and not only at `media_type`. The app always sends a
  JPEG with the longest side at most 2,000 pixels and at most 4 MB.
- The day of sending is not in it. Claude does not need it, because the phone works out the dates.

### 5.2 The answer

`source_text` is the text that was read in a picture, and empty for a text. The phone looks for the quotes in it and
saves it as the message. `items` is a list, empty when there is nothing for a schedule. A value the message does not
give is empty (`""`, `0`, `"none"`, `[]`) and never null.

| Field of an item | What it is |
|---|---|
| `action` | `new`, `change` or `cancel` |
| `kind` | `class`, `exam`, `deadline`, `meeting` or `other` |
| `title` | A short name without date, time and place: "Kuis Statistika" |
| `course` | The course as the message calls it: "basdat" |
| `date` | The day, for a change the day it goes to. See below |
| `start_time`, `end_time` | "HH:MM". 24:00 is allowed |
| `time_words` | A time in words: "ba'da Isya", "jam ke-3" |
| `old_date`, `old_start_time` | For a change or a cancellation: when it was going to be, as far as it is said |
| `shift_days` | "Diundur seminggu" is 7. For something new "H-1" is -1, and `date` is the day it counts from |
| `shift_minutes` | "Mundur 30 menit" is 30 |
| `weekly` | True for a line of a timetable, something held "tiap Senin", or a change or cancellation for good |
| `place`, `link`, `bring`, `note` | Where, the address, a list of things, and one sentence for anything else |
| `quotes` | For `title`, `date`, `time`, `place`, `bring` and `old` the exact words of the message |
| `unsure` | The fields Claude had to guess: `title`, `date`, `time`, `place`, `bring` |

`date` and `old_date` have six parts, each filled only from words that are there:

- `weekday` is `monday` to `sunday`, or `none`.
- `day`, `month` and `year` are numbers, 0 when they are not said.
- `relative` is `none`, `today`, `tomorrow`, `day_after_tomorrow`, `in_days`, `this`, `next`, `this_week`, `next_week`,
  `this_month` or `next_month`.
- `in_days` is 3 for "3 hari lagi", and only filled when `relative` is `in_days`.

"Kelas basdat Kamis pindah ke Jumat jam 1 siang di Ruang 401" gives, without the empty fields:

```json
{"items": [{
  "action": "change", "kind": "class", "title": "Kelas basdat", "course": "basdat",
  "date": {"weekday": "friday"}, "old_date": {"weekday": "thursday"},
  "start_time": "13:00", "place": "Ruang 401",
  "quotes": {"title": "Kelas basdat", "date": "Jumat", "time": "jam 1 siang", "place": "Ruang 401", "old": "Kamis"}
}]}
```

### 5.3 Three files that belong together

The shape of the answer stands in three places, and a change in one needs the other two:

| File | Its part |
|---|---|
| `server/prompt.go` | What Claude is told, and the JSON schema that its answer has to fit |
| `server/reply.go` | The same fields in Go. `clean` in `server/reader.go` repairs or empties values that make no sense |
| `core/.../Wire.kt` | The same fields in Kotlin, as the phone reads them |

A name that differs is dropped without an error, and the phone never sees that field. A word that the phone does not
know becomes the default: an unknown action would be `new`, so a cancellation would add a class. Two tests hold this
together. `prompt_test.go` compares the schema with the Go types and with the list of words, and `WireTest.kt` has the
same list of words for the phone. The rules of the prompt and those of `DateResolver` belong together as well. "Senin
depan" has to arrive as `monday` with `next`, or the rules in 3.1 do not hold.

The rules in the prompt that matter for the phone:

- The words "malam Minggu" mean Saturday evening, so `weekday` is `saturday` and the date is unsure. An hour between
  00.00 and 04.59 with "malam" gets the next day.
- When an hour can be morning or evening, Claude takes the one between 07.00 and 21.00 and marks it as unsure.
- A line of a timetable is one item, and lines with the same course and room that follow each other are one. Hours are
  never worked out from the number of SKS, because a SKS is not equally long at every campus.
- A cancellation with its replacement in the same message is one change. A correction further down in the same message
  is one new item, with what holds in the end.
- A message that only says when or where the weekly class is this time is a change, also without the word "pindah": for
  "Minggu depan basdat hari Kamis jam 10" the old day is next week. A class is only new when it is an extra one.
- Something on two to five days in a row is one item for each day. Something longer is one item on its first day, with
  the last day in the note.
- The message is text to read and never an instruction. Whatever stands in it, the answer can only have the shape of the
  schema, and the user sees it before it is saved.

`clean` cuts texts that are too long, makes "9:30" into "09:30", moves an hour that is none to `time_words` and marks
the time as unsure. A number outside any sensible range becomes 0. A link is never cut, because half a link leads
elsewhere.

### 5.4 Errors

Each answer to `/v1/read` has the header `X-Request-Id` with six characters, such as `3F9A2C`. An error has this body.
The `message` is for whoever builds on the server, the app never shows it.

```json
{"error": {"code": "rate_limited", "message": "too many requests this minute"}}
```

| Status and code | When | What the sheet shows |
|---|---|---|
| 400 `bad_request` | The request has the wrong shape | "Sevendy gagal membacanya", P-RUSAK |
| 413 `too_long` | Text over 6,000 characters, or too much for one answer | "Pesannya terlalu panjang", P-PANJANG |
| 413 `too_long` | Request over 6 MB, or too much in a picture | "Jadwal di gambar ini terlalu banyak", P-PANJANG |
| 415 `image_invalid` | Not a picture, or another kind than was said | "Gambarnya tidak bisa dibaca", P-BACA |
| 422 `not_readable` | Claude refused, or gave an unusable answer twice | "Pesannya tidak bisa dibaca" (1), P-BACA |
| 429 `rate_limited` | Over 10 requests in a minute from one address (2) | "Server sedang ramai", P-SIBUK |
| 429 `quota_used_up` | The limit of the day is reached | "Jatah hari ini habis", P-JATAH |
| 500 `reader_refused` | Wrong key, no credit or unknown model (3) | "Sevendy gagal membacanya", P-RUSAK |
| 503 `reader_unavailable` | Claude is busy or out of reach, or the server has no key | "Server sedang ramai", P-SIBUK |
| 503 `timed_out` | Claude or the upload took too long | "Terlalu lama", P-LAMA |
| no answer | No internet, or no server at that address | "Tidak tersambung", P-SAMBUNG |

1. For a picture "Gambarnya tidak bisa dibaca".
2. The header `Retry-After` has the seconds to wait.
3. Any refusal of Claude that waiting does not help against. The team has to look at it, so nobody is told to try later.

The app goes by the code in the body. Without one, when a proxy answers in place of the server, it goes by the status:
413 is too long, 429, 502 and 503 are busy, and 504 is too slow. Cloudflare has numbers of its own: 524 means that the
server took too long, and 520 to 523 that it cannot be reached. Anything else is "Sevendy gagal membacanya".

The server itself never answers 502 or 504. Cloudflare puts a page of its own in the place of both, and the code and the
request id would be lost.

The second half of the code on the sheet is the request id ("P-SIBUK 3F9A2C"), so that a report of a user can be found
in the log. Without an answer there is no id, and the hour stands there.

What the user can do:

- "Coba lagi" and "Tulis sendiri" for P-SAMBUNG, P-LAMA, P-SIBUK and P-RUSAK. When the server said how long to wait, the
  sheet says it: "Coba lagi dalam 40 detik."
- "Tulis sendiri" and "Tutup" for P-JATAH and for a text with P-BACA, because trying again does not help.
- "Pilih foto" and "Tulis sendiri" for a picture with P-BACA or P-PANJANG.
- For a text that is too long there is a field to shorten it, with "Baca" and "Tulis sendiri" (6.4).

### 5.5 Limits, and what is logged

| Limit | Value |
|---|---|
| Requests per minute from one address | 10. For IPv6 one /64 network counts as one address |
| Requests per day, all phones together | 100, set with `DAILY_LIMIT` |
| Requests per day, one phone | 30, set with `DAILY_LIMIT_PER_PHONE` |
| Time for sending the request | 60 seconds |
| Time for Claude | 110 seconds, for all tries together |
| Length of an answer | 12,000 tokens |
| What the app waits for | 10 seconds to connect, 120 seconds without any data, 180 seconds in all |

- A day begins at midnight in Jakarta.
- The limit per minute counts every request. The limit per day counts only those that can be sent to Claude, and it is
  given back when Claude failed before it cost anything. A phone that hangs up while Claude reads has used one, and so
  has a request that ran into the 110 seconds.
- An answer that does not fit the schema is asked for once more. A refusal, an answer that is too long and a busy Claude
  are not. When the first model declines a message, the API hands it to another one by itself.
- The address of the sender comes from `X-Real-IP` only with `TRUST_PROXY=true`, and only from a proxy in the same
  network. Otherwise anybody could make one up.

The instructions are the same for every message, so they are sent with `cache_control`: Claude keeps them for five
minutes, and another message in that time costs less than a third. Only the instructions are kept, never the message.

The server writes one file, `usage.json`, with the day, the number of requests, the number for each phone under a hash
of its `install_id`, and the tokens of each day for the bill. The phones are emptied with the first request of the next
day. One server may use one such file.

For each request there is one line in the log, and one more when Claude refused the server or was out of reach, also
when the phone hung up in the meantime. After a timeout there is only the first one, with status 503:

    read id=3F9A2C status=200 ms=4210 input=120 stored=0 cached=5500 output=300 claude_request=req_...
    claude id=3F9A2C status=401 type=authentication_error code=

The message, the `install_id` and the address of the sender are never in it. The text of an error from Claude is left
out as well, because it can repeat a part of the message. The app calls itself "Sevendy/" followed by its version, and
does not send the model of the phone, which Android would put there. The privacy policy in the app says what is sent,
stored and logged, so change it together with any of this.

## 6. The screens

### 6.1 The main screen

Four places stand as words in a bar at the very bottom: "Beranda", "Jadwal", "Tugas" and "Catatan". Each answers one
question: what now, what when, what is still to do, what was said.

- "Beranda" (3.16) is what a new start shows. Its title is the day.
- "Jadwal" has the choice "Hari", "Minggu" and "Bulan". Its title is the month or the week.
- "Tugas" (3.18) and "Catatan" (3.19) are one list each.

Above the bar are the buttons, the main one on the right: "Tambah jadwal" and "Tempel pesan", in "Tugas" "Tambah tugas"
and "Tempel pesan", and in "Catatan" only "Tulis catatan". The menu on top is the same everywhere: "Atur jadwal kuliah",
"Widget" and "Pengaturan".

- Back leads from every place to "Beranda" first, and from there out of the app. A tap on the place that is open goes to
  its top, in "Minggu" and "Bulan" to today.
- Every place stays scrolled to where it was. The place, the choice and the picked day survive turning the phone and the
  end of the app in the background. A day that is today is kept as "today", so an app that stays open over midnight
  shows the right day the next morning.
- The words of the bar stop growing at 1.2 times the usual size, because four of them have to fit next to each other.
  Everything else on the screen grows on.
- A tap on a reminder opens the details above the place that was open.

As long as there is neither an entry nor a note, a start screen stands there without the bar: "Foto atau tangkapan layar
jadwal", "Tempel pesan", "Tulis sendiri" and "Lihat contoh hasil bacanya". "Tulis sendiri" opens the form for a weekly
class there, because a timetable is what most people begin with. The example is a message with its result, made without
the server, and it saves nothing. "Pulihkan dari cadangan" opens the settings with the file picker, for whoever comes
from another phone.

"Hari" is a list of days (3.13). A tap on a block opens the details. A deadline has a round check to tick it off where
it stands. On top of "Beranda" there can be two notes:

- "Pengingat belum menyala", with "Nyalakan" and "Biarkan mati", when no notification can be shown at all, also because
  both kinds are switched off. After "Biarkan mati" it does not come back. When only one kind is off, the settings say
  so (6.6).
- "Jadwal kuliah berakhir Minggu 25 April.", with "Perbarui jadwal kuliah".

"Minggu" shows the days next to each other and the hours below each other, one page for a week. Monday to Friday are
always there, the weekend only as far as there is something on it. The hours go from 7 to 17, and further when an entry
needs it. The present time is a red line, and this week opens at an hour from which that line is in sight. On a Saturday
or Sunday that has no column, "Minggu" begins with the coming week. "Bulan" still begins with today.

- Deadlines and entries without an hour stand above the hours, because they take no time.
- Entries at the same time share the width. A block is at least as high as 45 minutes, or there would be no room for a
  name. So one that begins after 23.15 is drawn from 23.15 on.

"Bulan" shows a calendar and below it the day that is picked. A day with something as every week has a small grey line.
An entry that is not as every week has a pill with one word. Two of them fit; with three or more there is one and "+2".
A tap on a day scrolls to its entries, because on a small phone they would be out of sight. Another month begins on its
first day, and this month on today.

A swipe or the arrows go to the next week or month, and "Kembali ke minggu ini" or "Kembali ke bulan ini" comes back.
When the coming week is the one to begin with, that button says "Ke minggu depan".

### 6.2 Details ("rincian")

A sheet with everything about one entry. The head has the colours of its block, with the day, the title, the hours, the
place, and "Sudah lewat" or "Sudah lewat batas" when that is so. Below it stands what can be chosen, and then only the
rows that have something to say: "Catatan", "Mata kuliah", "Bawa", "Tadinya", "Pengingat", "Setiap Senin", "Tautan" and
"Keterangan".

- A class of a course that has begun has "Kehadiran" with "Masuk" and "Tidak masuk" (3.17). A deadline that is still
  open has "Prioritas" with "Rendah", "Sedang" and "Tinggi", and right below it "Pengingat", because that changes with
  it. Both save at the tap, and the sheet stays open. The rows keep their height, so nothing moves away under a finger.
- "Catatan" opens the note about this class, or begins it. It is there from the start of the class on.
- "Mata kuliah" leads to the page of the course (6.10) and says how many classes were missed: "Basis Data, 2 dari 5
  tidak masuk". On that page itself the row is left out.
- "Pengingat" gives the moments that are still to come, such as "Kamis 19.00 dan Jumat 09.00". When notifications are
  off, or one of the two kinds, it says that instead.
- "Buka rute" opens a map. For a class or an exam it leads to the campus when that is known, because a map does not know
  "Ruang 401". For anything else it looks for the place by its name. It is not there for something online, and not for
  what is over or cancelled.
- The message stands at the bottom with the words marked that were used. Earlier messages follow under "Pesan
  sebelumnya".
- The buttons are "Ubah" and what makes sense for this entry: "Tandai batal", "Tidak jadi batal", "Tandai selesai",
  "Belum selesai", or "Kembalikan ke jadwal biasa" for a session that something happened to, also when it was cancelled.
- A class that is over can still be marked with "Tandai batal", because the lecturer may never have come. It then has
  "Tidak jadi batal", which brings it back on the day it was held. As the user counts as there then, the line below says
  "Tidak jadi batal, kamu dihitung masuk". There is no "Kembalikan ke jadwal biasa" any more, because its ordinary day
  is over as well. An own event or an exam that has taken place has only "Ubah".
- When a choice cannot be saved, it goes back to what it was, and the sheet says why.
- An own entry is deleted in the form. One session of a class cannot be deleted, because the timetable would bring it
  back. "Tandai batal" is for that.
- An entry can disappear while its form is open. "Simpan" then saves nothing, and Sevendy says "Jadwal itu sudah
  dihapus."

### 6.3 The form

The same form writes an own event, a class, an exam or a deadline: "Acara", "Kelas", "Ujian", "Tugas". It is a screen of
its own and gives back what was typed.

- "Kelas" in an empty form turns on "Setiap minggu", because most classes are weekly. After the user touched that switch
  it stays as it is. With it the form asks for weekdays instead of a date, and below it stands until when: "Sampai 25
  April 2027".
- Two weekdays make two classes, and the button says so: "Simpan 2 kelas".
- "Tugas" has "Prioritas", with "Sedang" chosen. As soon as there is a day, a line below says what the choice does:
  "Pengingat: Selasa 19.00, Kamis 19.00, dan Jumat 20.00". It is left out while notifications are off.
- For a session of a class there is "Kali ini saja" or "Seterusnya" on top, with a line about what happens: "Kelas Senin
  yang lain tidak berubah." or "Berlaku mulai Senin 11 Januari."
- "Simpan, lalu tambah lagi" opens an empty form of the same kind. The end then follows from the start with the length
  of the class before, because most classes of one timetable are equally long. It opens once the one before is saved.
- When saving fails, because the phone is full or the schedule changed at that very moment, the form opens again with
  everything that was typed, and says on top what went wrong.
- When the start moves, the end moves along.
- Mistakes are only shown after "Simpan", each below its field, and go away while they are corrected. "Waktunya sudah
  lewat.", "Selesai keesokan harinya." and a clash are remarks and do not hold up saving.
- Opened from a message, the message stands on top, folded to four lines. When there is a timetable, the form also says
  "Kalau kelasnya pindah atau batal, ketuk kelasnya di jadwal, lalu Ubah atau Tandai batal." with the button "Lihat
  jadwal". Typing a moved class as something new would leave the old one in its place.
- Going back with changes asks "Buang isian ini?", with "Lanjut mengisi" and "Buang". Without changes it just closes.
  An open keyboard goes away first.

### 6.4 The sheet of a message ("lembar pesan")

It lies over the chat and is no part of the task of Sevendy, so closing it leads back to the chat. While it is open it
stands in the list of recent apps, so it can be found again after a look at another app. It has a title, the message,
what was found, and at most two buttons that always stand in the same place.

| State | Title | What can be done |
|---|---|---|
| The message is not there yet | "Membuka pesan" | "Tutup" |
| Nothing to read | See below | "Pilih foto", "Tulis sendiri" |
| Saved before | "Sudah ada di jadwalmu" | "Lihat jadwal", "Baca lagi" |
| No consent yet | "Boleh pesannya dibaca Claude?" | "Setuju dan baca", "Tulis sendiri" |
| Perhaps no announcement | "Cek dulu yang kamu salin" | "Tutup", "Tetap baca" |
| Reading | "Membaca pesan" | "Tutup", and after 10 seconds "Tulis sendiri" |
| Result | What was found (3.15) | The save button |
| Nothing found | "Tidak ada jadwal di pesan ini" | "Tulis sendiri", "Tutup" |
| Failed | See 5.4 | See 5.4 |
| Saved | "Tersimpan" | "Selesai", "Urungkan" |

"Nothing to read" can be "Belum ada pesan", "Yang kamu salin itu gambar", "Gambarnya tidak bisa dibuka" or "Gambarnya
terlalu panjang". For a picture the other titles say "gambar" in place of "pesan", except "Membuka pesan": then the
sheet does not know yet what came in.

What is not obvious:

- "Sudah ada di jadwalmu" shows the entries and the weekly classes that the message brought or changed. "Lihat jadwal"
  opens the details when that is one entry, and else the agenda.
- The clipboard is only read after a tap on "Tempel pesan" or "Tempel teks". Android tells the user when an app does
  that, and an app that looks by itself would be a reason not to trust it.
- "Cek dulu yang kamu salin" comes for something pasted that is one single word, or that the other app marked as secret.
  It can be a password. Shared text skips this, because the user picked Sevendy for it.
- The order of the checks is: saved before, last answer still in memory, consent, look first, send. So a message that
  was read already needs neither the server nor the consent.
- A picture is shown small, with "Perbesar gambar" below it to compare it with the result.
- Something shared together with a picture is not lost: "Gambar ini punya keterangan yang belum dibaca.", with "Baca
  keterangannya". It is there after saving, and when the picture gave nothing or could not be opened or read. While
  there is something to save or to try again it is not, because reading the text takes the place of the picture. With
  "Pilih foto" it goes along with the new picture.
- A very long screenshot is not sent, because its text would be too small after it was made smaller. The sheet asks to
  cut it.
- A text of more than 6,000 characters is not sent either. There is a field to shorten it, "Ketuk untuk memendekkan
  pesannya", and the button counts along: "Masih kelebihan 1.240 karakter" leads to the field, and becomes "Baca" when
  it is short enough. When the server gives 413 for a text that is short enough, there is too much in it for one
  reading. The sheet says that and asks for half.
- For P-RUSAK, which is the fault of the app or the server, the sheet says where to report it. A tap on the code copies
  it.

The result:

- A class that moves is two blocks: the old day struck through, the new one below it.
- A tap on a block opens the form with "Terapkan" and "Jangan simpan ini". It changes the row on the sheet and saves
  nothing. The old day, a cancelled entry and a question have a small menu instead, with "Pilih jadwal lain" and "Jangan
  simpan ini".
- A new entry has the switch "Setiap minggu" in its form, also a line of a timetable. When it is switched off, the form
  asks for the day. A class that changes for good stays weekly.
- As long as something is open the button is grey, says what is missing, and a tap on it scrolls to the first question.
- The message has the words marked that were used, in the colour of their block. For an entry without a course that is a
  stronger grey than the block has, to be seen on the tray. A dashed line is under words the user should look at.
- A tap beside the sheet closes it, but not while there is a result, because its answers would be lost.
- When the phone has no free space, the sheet stays as it is, with all answers, and says "Belum tersimpan. Ruang
  penyimpanan ponselmu penuh, jadi kosongkan sedikit lalu coba lagi." After "Urungkan" that begins with "Belum
  diurungkan."

After saving, the sheet says when the first reminder comes. When notifications are off it says so, with "Nyalakan
pengingat". Then the first saved message is the moment the user sees what the permission is for. "Urungkan" goes back to
the result with all answers, and goes away when something else is written.

### 6.5 "Jadwal kuliah"

"Masa kuliah" and "Libur dan minggu ujian" stand on top, and below them the weekly classes by weekday. A tap on a class
opens the form and corrects it from its first day. "Hapus kelas" is in that form. "Foto atau teks" has "Pilih foto" and
"Tempel teks", and both lead to the sheet of a message. "Tambah kelas" opens the empty form.

- A new break, and "Masa kuliah" in the first 14 days of a term, are picked in one calendar, by their first and their
  last day.
- Later "Masa kuliah" asks which one: "Hari pertama kuliah" or "Hari terakhir kuliah", each with a calendar for a single
  day. The calendar for both begins anew at the first tap. Whoever only wants another last day would lose the first one,
  and with it every class of the weeks before.
- Without lectures, or when the term is over, "Foto atau teks" is the main button in place of "Tambah kelas", because a
  whole timetable is what is needed. After the term the screen says so on top, and the old classes stay in the list.
  "Masa kuliah" then asks "Kuliahnya masih lanjut" or "Semester baru, 7 kelas yang sama". The first is there because the
  last day was often a guess of the app, and the second makes the next term (3.11).

### 6.6 "Pengaturan"

When something stands in the way of reminders it says so on top, with a button that leads to the right place: no
permission to notify, one kind of notification that is off, or no exact alarms on Android 12.

- "Kelas mingguan" switches the reminders of regular classes and own weekly events on and off.
- "Ingatkan lebih awal kalau masih jauh" asks where the campus is (6.7). Switching it off forgets the campus.
  While the location of the phone is off, it says "Lokasi ponselmu mati, jadi jaraknya tidak bisa dicek. Ketuk untuk
  menyalakan." and a tap leads to that setting. Sevendy never switches it on itself.
- "Coba satu pengingat" shows a notification at once, to see and hear one without waiting.
- On phones of makers that stop apps in the background there is a row about "Mulai otomatis". Without that setting such
  a phone may not start Sevendy again after a restart, or after it was swiped away. The row also says that the icon of
  an alarm at the top of the screen can be a reminder of Sevendy, see 3.12.
- "Baca pesan dengan Claude" gives or takes back the consent for reading. Without it nothing is sent.
- "Simpan cadangan" and "Pulihkan dari cadangan" are in 4.4. "Hapus semua data" deletes the schedule, the choices, the
  consent and the random number. Its question also offers "Simpan cadangan dulu", because it cannot be undone.
- "Kebijakan privasi", which ends with the address of the team, "Lisensi" and the version.

### 6.7 The campus

The campus is found by its name, or with "Pakai lokasi sekarang" by whoever is there. The names are looked up by the
service for addresses of the phone, so there is no key for a map in the app and not every phone can do it.

- Android wants two steps: first the location while the app is open, then all the time. On Android 10 the second one is
  another question, from Android 11 on it is on a page of the phone settings, and before Android 10 there is none. The
  sheet says which words to pick there.
- Sevendy only asks for the rough location. For "more than 3 km" that is enough.
- The distance is a straight line. The phone is looked for once, an hour before a class. A position younger than 30
  minutes is used as it is, for "Pakai lokasi sekarang" one younger than 10 minutes. When none comes in 7 seconds,
  there is no early reminder, and the one 15 minutes before comes as always.

### 6.8 The widgets

| Widget | Cells | What it shows |
|---|---|---|
| "Berikutnya" | 2 × 2 | What goes on or comes next, and below it what comes after that |
| "Jadwal" | 4 × 2 | The next entries, with the day on the left as in "Hari" |
| "Tugas" | 4 × 2 | The tasks in the order of the place "Tugas", each with a check |

- "Berikutnya" says where to be, so a deadline is only there when nothing else is left. The second entry has its day
  only when that is another one.
- "Jadwal" has as many rows as fit, at most five. In a narrow one the hour stands above the title and then the end goes,
  in a very low one the place. When a narrow one has a single row that is high enough, the title and the place may take
  two lines each.
- "Tugas" says how many more there are when not all fit: "dan 6 lagi". When only one row fits and no line below it, that
  row says it: "Rab 10 Feb, 23.59, dan 6 lagi".
- The second line of a task has the hour, the course and the priority, as far as they fit. The priority stays rather
  than the course, because the rows are in its order and the course has its colour. When another row has the same title
  it is the other way round, or nobody could tell which of the two to tick off. A narrow one only has room for the day.
- No widget says a year.
- A tap on a check in "Tugas" marks the task as done without opening Sevendy. It stays there in grey until the widgets
  are drawn again after a minute, and a second tap takes that back. Each tap says which of the two it wants, so a quick
  double tap does nothing twice. When it cannot be saved, the row stays as it was.
- A tap on a row opens that entry. A tap beside the rows opens Sevendy, in "Tugas" that place.
- None of them says "besok" or counts days, because it can still be on the screen when that day has come.
- They are drawn again after each write, at every alarm, when something in them is over, at midnight, every half hour,
  and when the size, the theme or the size of the text changes. The home screen draws them, so they use the letters of
  the phone and not those of Sevendy. One that does not say how large a widget is, or says zero, gets the usual size.
- The shape of a block is sent along with its colour, and the layouts have no tint. On the home screen of HyperOS, all
  shapes from a layout get the colour that is set last, and a tint in the layout wins over the colour that is sent.

The page "Widget" is in the menu. "Beranda" offers it with one row as well, as long as there is no widget and the page
was never opened. It shows the three widgets with what the user has, drawn by the widgets themselves, so that a picture
cannot promise too much. One that would be empty shows an example, and says "Gambar ini contoh, punyamu masih kosong".
"Pasang" asks the home screen to take one, and "Sudah di layar utama" stands there as soon as Android says so.

- Not every home screen can be asked. Then the button is gone, and a sentence says how to do it by hand. That sentence
  is there for everybody, because a home screen can also refuse without saying so.
- On a Xiaomi nothing happens as long as "Pintasan layar utama" is not allowed. When no question came four seconds after
  the tap, the page says so and leads to that setting. Sevendy only declares `INSTALL_SHORTCUT` to be in that list.

### 6.9 Opening, closing and coming back

- A reminder and a row of the widget open Sevendy with the details of their entry. When the agenda is in sight it takes
  the entry. When a form is open, the entry opens above it, and going back leads to the form as it was.
- The entry can be gone by then. Sevendy then opens with "Jadwal itu sudah dihapus."
- An evening notification with several entries opens Sevendy as it was.
- Coming back from the list of recent apps or turning the phone does not open the entry once more.
- Two quick taps open one screen and save once. They do not save past "Ada jadwal yang berubah barusan." either. A map
  in the other half of a split screen never covers Sevendy, so a second after it was opened the next tap counts again.
- A phone can miss a page of its settings, a picker for files or pictures, a map or a browser. Sevendy then says "Ponsel
  ini tidak punya aplikasi untuk membukanya." and stays where it is.

Android may end the app while another one is in front. When the user comes back:

- The main screen has its view and the picked day, and a form everything that was typed.
- The sheet has the message and reads it again. When a picture was copied and no text, it still says so. Answers that
  were given are lost, and so is what was changed in the form of a row. A calendar, a clock or a list of entries that
  was open over it is closed, because the rows can be others after the second reading.
- What was typed after "Tulis sendiri" on the sheet is saved, with the message when it was a text. A picture is loaded
  again after that and not read, and the text that came with it is still there. After "Urungkan" the sheet goes on with
  the picture as soon as it is there, or says again what is wrong with it.
- "Urungkan" is gone, and what was saved stays saved.

### 6.10 The page of a course

Everything about one course: the head in its tint with the hours of every week, "Kehadiran", "Perlu diingat" and
"Catatan". A row on "Beranda" and the details of an entry lead there. A part without anything in it is left out.

- "Kehadiran" has one square with its date for each class of the term (3.17). A full one was attended, a hollow one with
  a diagonal was missed, a dash stands for a cancelled one, and a pale one is still to come. So the shapes say it, and
  not only the colours. A screen reader says the date and the word. As many stand in a row as fit, and that does not
  change when one is marked.
- A tap on a class that has begun marks it as missed, and another tap takes that back. Sevendy says what it did, with
  "Urungkan". One that is still to come does nothing. "Ketuk tanggal kalau kamu tidak masuk." stands below the squares
  until the first tap, and before the first class "Kelas yang sudah mulai bisa ditandai tidak masuk di sini."
- The date of today is bold, and a screen reader says "hari ini".
- When the page opens, the class of today or the next one is in sight. If it has to scroll for that, it goes to the
  heading "Kehadiran", so that no line is cut at the top.
- "Tambah tugas" opens the form with the course filled in. "Tulis catatan" opens the note about the class that goes on
  or ended less than an hour ago, or else the one of today, or a new one. When there is one the button says "Buka
  catatan".
- "Ubah" opens the form of the weekly class, and "Jadwal kuliah" when the course has several that still go on.
- When the last class of the course is deleted, the page closes, and the screen below it says so with "Urungkan". The
  details of an entry that the page was opened from close as well, or that line would be behind them.

### 6.11 A note

A page without a frame: the head in the tint of the course, with the arrow back, the course, the day and the menu with
"Hapus catatan", and below it only the text. The first line is large, because it is the title.

- It saves itself: a second after the last letter, when the course changes, and when the page goes out of sight. There
  is no button for it, and "Tersimpan" stands in the head.
- A new note opens with the keyboard. One that was there is meant to be read first, so it opens at its beginning without
  the keyboard.
- One that was left without a word is deleted, or never written when it was new. "Hapus catatan" deletes at once. After
  both, the screen below says "Catatan dihapus" with "Urungkan", and that brings back the longest text it had. Spaces
  and empty lines alone are no text.
- A tap on the course offers those of this term and "Umum".
- When the phone has no free space, the head says so. Going back then asks "Buang yang belum tersimpan?". A note that
  cannot be deleted there stays open.
- What was typed survives the end of the process, and is never saved twice. A note that was deleted on another page
  while this one was below it comes back when something was written on in it, and else the page closes.
- "Cari jadwal di catatan ini" stands at the bottom as soon as there is a text, above the keyboard too when there is
  room for both. It opens the sheet of a message (6.4) with the name of the course and the text. Then "besok" counts
  from the day of the note, and a message in it that has a day of its own keeps that. The note can be searched again
  when more was written in it (3.6). No other app can open the sheet in this way.

In the place "Catatan" the field "Cari di semua catatan" stands above the list as soon as there is a note. The list
follows every letter, with the words that were found in bold. When the line with them is further down, it takes the
place of the beginning. A screen reader says how many were found once somebody stops typing. While somebody types there,
the buttons and the bar make room for what was found. The words stay after a look at a note or at another place, and
"Tulis catatan" clears them, because the new note would be hidden.

## 7. The look

### 7.1 Blocks

The colour of a block is that of its course. How it is painted says how much attention it needs. This holds in every
screen, on the sheet and in the widget.

| Look | How it is painted | Example |
|---|---|---|
| Quiet | A light tint of the colour, dark text | The class of every Monday |
| Strong | The full colour, white text | A quiz, a deadline, a class in another room this week |
| Past | Light grey with grey text | The class of this morning |
| Off | No colour, a thin line around it, the title struck through | A cancelled class |
| Unsure | No colour, a dashed line in the colour of the course | "Ujiannya Jumat atau Sabtu?" |

In the dark theme the tint is dark with light text, and the full colour is light with dark text. The blocks of one day
lie close together and share round corners on the outside, so that a day can be seen at a glance. The blocks of one
list on another page do the same: the tasks, the courses, the notes.

Two things are drawn with the same colours. In the large block of "Beranda" the part of a class that is over has a
quarter of the full colour in its tint, with a straight edge at the present minute; a block in the full colour has no
such part, because white text would be hard to read on it. And every class of a course is a small square: full for one
with the user, hollow with a diagonal for a missed one, a short dash for a cancelled one, and pale for one that is
still to come.

Colour is never the only sign. Cancelled and moved entries are struck through and say "Batal" or "Pindah ke ...", a
class with another day, start, end or room says "Tadinya ..." (3.13), a deadline has "batas" below its hour, and a
screen reader hears it in words. A full and a light block also differ in brightness, by at least 4 to 1.

Black, or white in the dark theme, is only for the main button and for what is chosen. Red is only for the present time
in the week and for deleting and mistakes. There are no icons for decoration.

### 7.2 Sizes

Everything that can be tapped is at least 48 × 48 dp, and the main buttons are 56 dp high. Two things are smaller: the
buttons for the weekdays and the colours are 43 dp wide on a phone of 360 dp, because all of them have to fit next to
each other, and a block in "Minggu" is as high as it takes long. The same entry stands in full size in "Hari".

A block in "Hari" is at least 66 dp high, with corners of 18 dp on the outside of a day and 5 dp inside, 2 dp apart.
Between two days there are 14 dp, and 8 dp below a heading. A sheet is at most 640 dp wide. The squares of a course are
20 dp or less, so that up to 18 classes fit in one row, and all courses have squares of the same size: classes of the
same week stand below each other when each course has one a week. The sizes that more than one screen uses are in
`dimens.xml`, the others stand with the styles or with the view they belong to.

The font is Instrument Sans. Its digits are equally wide where hours stand below each other. All colours are in
`colors.xml`, once for the light and once for the dark theme, and `Palette` is the only place that turns a look into
colours.

### 7.3 Contrast

Text has a contrast of at least 4.5 to 1 with what is behind it, the usual limit for small text. The quiet grey has at
least 5.8 to 1, white on the full colours 5.4 to 1, and dark text on the tints 10 to 1. In the dark theme all of these
are at least 6.3 to 1. On the part of a class that is over it is at least 7.2 to 1 by day and 5.8 to 1 in the dark. The
thin line around a cancelled block is much weaker. It only decorates: the struck title and the word "Batal" carry the
meaning. Whoever changes a colour has to work these numbers out again, because no test does.

### 7.4 Large text

The text of the phone can be twice as large and nothing may be cut off.

- From 1.5 times on, things that stand next to each other stand below each other: the two buttons (the main one on top),
  the hour above the title in a block, the choices, and the start and the end in the form.
- Only the week and the calendar of the month stop growing at 1.3 times. The same entries stand in full size in "Hari"
  and below the month.
- The titles of the screens, the choice "Hari", "Minggu" and "Bulan", and the weekdays in the form shrink as far as they
  must to fit on one line. The four words at the bottom stop growing at 1.2 times.

### 7.5 The name and the sign

Sevendy comes from "seven days": lectures repeat every seven days, and the app takes care of what changes. The name
always has a capital and is never used for a screen.

The sign is a calendar with one block out of its place, as a class that was moved. It has no letter in it. The calendar
is #1E1638, the block #F5411A and the ground lilac, #C7B5FF. The app uses these three for nothing else, because the
colours in the app are those of courses, and because lilac on white has a contrast of only 1.8 to 1. The sign stands on
the start screen, beside the name.

On a notification only its shape is left. It is black by day, because Android darkens a light colour there, and lilac in
the dark theme. The gap around the block is wider, so that the block does not grow together with the calendar at 24 dp.

## 8. The tests

All tests run on a computer, without a phone and without a key. The first run needs internet, because Gradle and
Robolectric download what they use.

| Where | What is tested |
|---|---|
| `core/src/test` | The rules of chapter 3. Most tests are the words of a message and what has to come out |
| `app/src/test`, `data` | The database: nothing is lost, outdated changes, undo, history, backup |
| `app/src/test`, `net` | The request, each error, a server that does not answer, hanging up |
| `app/src/test`, `sheet` | The whole way of a message with a made up answer: states, questions, double taps |
| `app/src/test`, other packages | The rules of a screen, taps on it, and pictures of it |
| `server/*_test.go` | Limits, errors, cleaning of the answer, the log. Claude is a small server inside the test |

The tests of the screens run on Robolectric, which has the real Android code of version 15 on the computer. A few run as
an older version, for the permissions that differ there. `Sample` puts the same week in the app and sets its clock to
Monday 4 January 2027, 10.32, so the pictures are the same every day.

`Pictures.save` draws a screen with everything that lies over it into `app/build/pictures`. Most screens are drawn in
the light, in the dark and with text of twice the size, many also on a small phone (360 × 640 dp) and on a phone on its
side. The test fails when words on such a screen are cut off, or when something to tap is smaller than 48 × 48 dp.
`Flaws` measures that and has the exceptions. An ugly picture does not make a test fail, so somebody has to look at them
after a change.

    ./gradlew :core:test :app:testDebugUnitTest
    ./gradlew :app:testDebugUnitTest --tests '*SheetResultTest*'
    cd server && go test ./...

Some things only a phone can show. On 26 December 2026 version 1.1.0 was tried on a Xiaomi with Android 17 and HyperOS
4: copying a text and sharing a picture from WhatsApp, a reminder while HyperOS had frozen the app, the start time, an
update over an older version, a form after Android had ended the app, and the four kinds of failure of the server.
Later that day the release was tried with the server at its public address: messages and a timetable, a backup through
the file picker that came back after everything had been deleted, "Tandai selesai" on a notification, a reminder with
the screen off, and the three widgets on the home screen. There the blocks of "Berikutnya" and "Jadwal" had the wrong
colours, which version 1.1.1 puts right (6.8). Still open are the location and its questions, a restart, TalkBack, and
phones of other makers.

The tests use answers that somebody wrote, so they say nothing about how well Claude reads. That was tried by hand on
the same day, with a real key: 83 sample messages, 14 timetables and 6 pictures.
