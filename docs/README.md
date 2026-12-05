# Learn this project: start here

These docs teach you the file-share backend from zero to interview level.
Read them **in order**. Each one builds on the one before.

| # | File | What you learn | Time (2–3 h/day) |
|---|---|---|---|
| 1 | [01-tech-stack.md](01-tech-stack.md) | What each tool is, why it was chosen, what the alternatives are | 2 days |
| 2 | [02-spring-boot-basics.md](02-spring-boot-basics.md) | How the app starts, the layers, every annotation in this project | 3 days |
| 3 | [03-data-model.md](03-data-model.md) | What is stored in MongoDB, and why it is stored that way | 2 days |
| 4 | [04-request-flows.md](04-request-flows.md) | Upload, info, download, delete, cleanup: step by step | 3 days |
| 5 | [05-security.md](05-security.md) | Random codes, hashing, file-type checks, safe names, headers | 2 days |
| 6 | [06-concurrency.md](06-concurrency.md) | Race conditions and atomic updates (the "senior" part) | 3 days |
| 7 | [07-reliability.md](07-reliability.md) | What happens when something fails halfway | 2 days |
| 8 | [08-testing-with-postman.md](08-testing-with-postman.md) | Run the backend and test every endpoint by hand | Day 1, then use it every day |
| 9 | [09-interview-prep.md](09-interview-prep.md) | Explain the project, answer "why", scale it to 1 million users | Ongoing |

> **Do this first:** set up the backend and Postman using [file 8](08-testing-with-postman.md), sections 1–3.
> Then every time a doc says "try it", you can actually try it.

---

## How to study: the method

Reading is not understanding. You have read AI-generated code before and still felt lost.
That's because reading is passive. Understanding comes from **doing** and **explaining**.

For **every** doc, do these 6 steps:

| Step | What you do | Why it works |
|---|---|---|
| 1. Skim | Read the doc once, fast. Don't stop on hard parts. | You get the map before the details. |
| 2. Read with code | Read again with the code open next to it. Click every link. | You connect the idea to the real lines. |
| 3. Run it | Make it happen in Postman (file 8). | You see real behaviour, not just text. |
| 4. Break it | Do the "Break it" exercises. Change code, see what fails, undo. | You remember a bug you caused for years. |
| 5. Explain it back | Close everything. On paper, explain the topic in 5–10 sentences, as if teaching a friend. | The places where you get stuck are exactly your gaps. (This is called the *Feynman technique*.) |
| 6. Checkpoint | Answer the checkpoint questions **before** opening the answers. | Trying to remember builds memory. Re-reading doesn't. |

**Only move to the next doc when you can do steps 5 and 6.**

To undo a "Break it" change: `git checkout -- <file>` (or `git stash`).

### Rules while you learn

1. **Never paste code you can't explain line by line.** Not from AI, not from Stack Overflow.
2. **Type code by hand.** Typing makes you read every character.
3. **Ask AI "why", not "write it".** Research on AI-assisted learning found that people who let AI do the work learned much less. People who asked it conceptual questions kept their learning.
4. **Come back later.** After 3–4 days, answer the checkpoints of earlier docs again. Memory fades unless you pull it back (*spaced repetition*).
5. **Write it in your own words.** If you can only repeat the doc's sentences, you memorised it but don't understand it.

### How to use Claude (or any AI) as a tutor, not a code machine

Good prompts:

- "Quiz me on `docs/06-concurrency.md`. One question at a time. Don't give the answer until I try."
- "I think `removeBytes` works like this: ... Is that right? What am I missing?"
- "Put one bug into `ShareService.download` in a copy of the code. Don't tell me where. I'll find it."
- "Act as a strict interviewer. Ask me about my file-share project and push back on weak answers."
- "Explain `findAndModify` with a real-life example, then ask me a question to check I got it."

Bad prompts (while learning): "write the test for me", "fix this", "explain the whole file".

---

## Mastery checklist

You understand this project when you can do all of these **without notes**:

- [ ] Draw the 3 pieces (frontend, backend, MongoDB) and say what each one does
- [ ] Explain why each technology was chosen, and name one alternative for each
- [ ] Follow an upload from the HTTP request to the database, naming every class it passes through
- [ ] Explain what a race condition is, and show where this project prevents one (there are 5+ places)
- [ ] Explain what happens if the server loses power in the middle of an upload
- [ ] Explain why the delete code is hashed, and why SHA-256 is fine here but not for passwords
- [ ] Explain why a link that expired 1 minute ago can't be downloaded, even though cleanup hasn't run yet
- [ ] Test every endpoint in Postman, including every error case
- [ ] Answer: "How would you change this for 1 million users?"

---

## What is unfinished in the project right now

I found these while reading the code. Fix them yourself **after** you understand the related doc.
They are great practice.

| Problem | Effect | Learn first |
|---|---|---|
| [backend/Dockerfile](../backend/Dockerfile) is empty | `.\run.ps1 start` fails | [01](01-tech-stack.md) (Docker part) |
| No `frontend/` folder | The `frontend` service in compose can't build | — |
| 7 test files are empty (0 bytes): `ShareServiceIntegrationTest`, `MutableClock`, `TestClockConfiguration`, `FileTypeCheckerTest`, `DeleteCodesTest`, `CodeGeneratorTest`, `FileNamesTest` | Almost nothing is tested automatically | [08](08-testing-with-postman.md) |
| [Exception.java](../backend/src/main/java/com/example/fileshare/share/Exception.java) is empty | Nothing (but delete it) | — |
| [README.md](../README.md) is one line | Nobody knows what the project is | All docs. Writing it yourself is the final test. |
