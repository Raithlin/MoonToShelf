# Project working agreements

Read /home/stephen/Work/agent-context/AGENTS.md and relevant PAC context.
Use TDD: verify Red before implementing behaviour; Green; then refactor.
Use British English for prose and established conventions for the implementation
language. Ruby/web work is archived under archive/ruby-prototype/ for reference;
do not resume it as the active application. The archive is local-only and must
remain ignored; never force-add or push it. If present, preserve SHA256SUMS.
Run python scripts/check-repository-hygiene.py after repository layout changes.

Keep Git local until explicitly authorised to publish. No Calibre dependency.
Target a self-contained Android app, distributed free through F-Droid first.
Google Play is deferred. Original project code is GPL-3.0-or-later; retain
third-party licences. Follow docs/F-DROID.md; do not add proprietary SDKs,
billing or remote licence checks. Never equate F-Droid preparation with a built
APK, a reproducible build, submission or acceptance. Publishing still requires
explicit authorisation.
App/repository name: MoonToShelf. Exact approved description:
"From Moon+ Reader to your GoodReads shelf". Naming is settled; do not reopen it.
The private Raithlin/MoonToShelf repository was explicitly authorised and created.
Steve authorised the initial beta source commit and push. Keep the repository
private; further publication or visibility changes require permission.
Application ID: za.co.raithlin.moontoshelf (min/target SDK 36).
Publisher: Metcalfe Software, currently Steve's sole-proprietor trading name.
See docs/ANDROID-FOUNDATION.md for tested tools, build commands and limitations.
Explain consequential design changes before implementation.
Never infer meaningful reading from opening a book or completion from progress.
Do not interpret Moon+ file_id or HTTP upload time as a reading-event timestamp.
Never borrow another application's Goodreads developer credentials.
Keep credentials, browser state, private book captures and local databases out
of Git and diagnostic output. Do not bypass authentication or bot challenges.
Ask Steve for the exact book/edition and authorised operation before any live
Goodreads change. Preserve ratings, reviews, custom shelves and reading history.
Maintain docs/HANDOVER.md with evidence and limitations.
