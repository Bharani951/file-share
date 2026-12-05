# 05 · Security: who could attack this, and how the code stops them

**Goal:** for each attack, you can say what the attacker tries, which code stops it, and why that defense works.

Security starts with one question: **"What can a bad person do with this?"** (*threat modelling*).
This app is public: anyone can upload, and anyone with a link can download. So:

| # | Attacker tries to… | Defense | Code |
|---|---|---|---|
| 1 | Guess other people's links | Long codes from a secure random generator | [CodeGenerator.java](../backend/src/main/java/com/example/fileshare/share/CodeGenerator.java) |
| 2 | Delete other people's files | Secret delete code, stored only as a hash, compared safely | [DeleteCodes.java](../backend/src/main/java/com/example/fileshare/share/DeleteCodes.java) |
| 3 | Upload malware disguised as a PDF | Extension allowlist + content check with Tika + Office check | [FileTypeChecker.java](../backend/src/main/java/com/example/fileshare/share/FileTypeChecker.java) |
| 4 | Use a nasty file name | Name cleaning | [FileNames.java](../backend/src/main/java/com/example/fileshare/share/FileNames.java) |
| 5 | Make the browser run an uploaded file | Safe download headers | [ShareController.java:76–90](../backend/src/main/java/com/example/fileshare/share/ShareController.java#L76-L90) |
| 6 | Call the API from another website in a visitor's browser | CORS allows one origin only | [WebConfig.java](../backend/src/main/java/com/example/fileshare/config/WebConfig.java) |
| 7 | Fill the server's disk | 100 MB per file, 400 MB total | `application.properties`, [StorageQuota.java](../backend/src/main/java/com/example/fileshare/share/StorageQuota.java) |
| 8 | Learn about the server from error messages | Friendly, fixed error texts, no stack traces | [GlobalExceptionHandler.java](../backend/src/main/java/com/example/fileshare/common/GlobalExceptionHandler.java) |

---

## 1. Link codes that can't be guessed

```java
private static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"; // 62 chars
static final int LENGTH = 10;
private final SecureRandom random = new SecureRandom(); // not Random: codes must be unpredictable
```

**How many codes exist?** 62 choices for each of 10 positions: 62¹⁰ ≈ **8.4 × 10¹⁷** (840 million billion).

**Can an attacker guess one?** Say they try 1,000 codes per second for a whole year (31.5 billion tries), and there
are 10,000 active links. Chance of hitting **any** link: about 31.5 × 10⁹ × 10⁴ / 8.4 × 10¹⁷ ≈ **0.04%**.
In practice that many tries would also be noticed and blocked (see "What's missing" below).

**`SecureRandom` vs `Random`:** `java.util.Random` is **predictable**. Its next numbers can be worked out from a few
numbers it already produced. An attacker who uploads a few files and sees their codes could predict the next codes,
which means **other people's links**. `SecureRandom` uses the operating system's secure randomness, which can't be predicted.

> **Rule:** anything that acts like a password or a key (codes, tokens, reset links) must use `SecureRandom`.

Your code's comment (line 8) says these codes are longer than your earlier project's (7 characters). Here a guessed code opens a **private file**,
so it's worth more to an attacker.

---

## 2. The delete code: hashed, compared in constant time

### What it looks like

```java
private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"; // 31 chars: no I, L, O, 0, 1
private static final int LENGTH = 12;                                     // shown as K7QM-29XD-HP4R
```

- **No `I L O 0 1`:** people copy delete codes by hand, and these characters are easy to confuse (`O` vs `0`, `l` vs `1`).
- **`LENGTH = 12` in groups of 4:** 31¹² ≈ **7.9 × 10¹⁷** possible codes (about 59 bits of randomness), and groups of 4 are easy to read.
- **`normalize`** ([line 56–58](../backend/src/main/java/com/example/fileshare/share/DeleteCodes.java#L56-L58)): `k7qm 29xd-hp4r` and `K7QM-29XD-HP4R` count as the same code. Kind to humans.

### Why store only the hash?

A **hash** (here SHA-256) turns any text into a fixed-length fingerprint. You **can't go backwards** from the fingerprint to the text.

```
"K7QM29XDHP4R"  ──SHA-256──▶  "9f2c…e81a"     (easy)
"9f2c…e81a"     ──────✗────▶  "K7QM29XDHP4R"  (impossible in practice)
```

The database stores only `deleteCodeHash`. To check a code, hash what the user sent and compare the two hashes.

**Why bother?** If someone gets a copy of the database (a leaked backup, a stolen laptop, a misconfigured server),
they still **can't delete anyone's files**, because they don't have the codes.

### Why is SHA-256 fine here, when passwords need bcrypt?

This is a great interview question.

| | Passwords | This delete code |
|---|---|---|
| Who chooses it | A human, often weak (`priya123`) | `SecureRandom` |
| Randomness | Low. Attackers try common passwords first. | ~59 bits, fully random |
| Attack on a leaked hash | Hash millions of guesses per second until one matches | 7.9 × 10¹⁷ codes to try. Far too many, even at billions per second. |
| Correct hash | **Slow** hashes (bcrypt, scrypt, Argon2) to make each guess expensive | **Fast** hash (SHA-256) is enough |

> **Rule:** slow hashes protect *weak, human-chosen* secrets. Long random secrets are already strong, so a fast hash is enough.

### Constant-time comparison

```java
return MessageDigest.isEqual(hash(code).getBytes(...), expectedHash.getBytes(...));
```

A normal `equals` stops at the **first different character**. So a guess with a correct first part takes slightly
longer to reject. By measuring tiny time differences over many tries, an attacker could guess character by character
(a *timing attack*). `MessageDigest.isEqual` always takes the same time. Because hashes are compared (not the codes themselves),
the risk here was already small, but this is the correct habit.

### Sent in a header, shown once
- Sent as `X-Delete-Code` header, not in the URL (URLs are logged). See [04](04-request-flows.md).
- Shown **only in the upload response**. After that, nobody (not even the server) can show it again.

---

## 3. Disguised and dangerous files

**The attack:** upload `invoice.pdf`, which is really a Windows program. The friend downloads it and runs it.

**Why the obvious checks don't work:**
- The **file name** is chosen by the uploader → can lie.
- The **`Content-Type`** the browser sends is also chosen by the uploader (anyone can change it in Postman) → can lie.
- Only the **content** tells the truth.

[FileTypeChecker.check](../backend/src/main/java/com/example/fileshare/share/FileTypeChecker.java#L70-L101) uses 3 layers:

```
 Step 1: Is the extension on the allowlist?           pdf jpg jpeg png webp docx xlsx pptx txt
         (application.properties line 14)             no → 415 "Files ending in .exe can't be shared."
            │
            ▼
 Step 2: Tika reads the first bytes ("magic bytes").  %PDF → application/pdf
         Does the real type match the extension?      MZ   → Windows program
                                                      no → 415 "Its name says PDF, but its content is a Windows program."
            │
            ▼
 Step 3: Office files only (docx/xlsx/pptx are ZIPs inside):
         - must contain [Content_Types].xml and the main part (word/document.xml …)
         - must NOT contain vbaProject.bin (macros = code that can run)
                                                      no → 415
```

**Details worth knowing:**
- **Allowlist, not blocklist** ([line 61–67](../backend/src/main/java/com/example/fileshare/share/FileTypeChecker.java#L61-L67)). Listing "bad" types (`exe`, `bat`, `js`, …) always misses one.
  Listing "good" types is safe by default. Even the config can only turn on extensions the code knows how to check (`.filter(KNOWN::containsKey)`).
- **Tika is not given the file name** ([line 80](../backend/src/main/java/com/example/fileshare/share/FileTypeChecker.java#L80)). On purpose, so it can't be influenced by the name.
- **Why Office needs step 3:** a `.docx` is a ZIP archive. `tika-core` only sees "a ZIP". So the code opens the ZIP's table of contents (without unpacking) and checks for the parts every real Office file has.
- **No SVG, no HTML:** they can contain JavaScript. They're not on the allowlist, and the error message for SVG says why ([line 145](../backend/src/main/java/com/example/fileshare/share/FileTypeChecker.java#L145)).
- **The detected type is what's stored and sent** in `Content-Type` on download. Never the uploader's claim.

---

## 4. Nasty file names

[FileNames.clean](../backend/src/main/java/com/example/fileshare/share/FileNames.java#L13-L33):

| Attack | Example input | Result | Why it matters |
|---|---|---|---|
| **Path traversal** | `../../etc/passwd`, `C:\Users\me\a.txt` | `passwd`, `a.txt` | If a name were ever used as a disk path, `../` could escape the folder |
| **Header injection** | `a.txt\r\nSet-Cookie: x=1` | `a.txtSet-Cookie: x=1` | The name goes into the `Content-Disposition` header. A line break would start a **fake new header**. |
| **Broken quotes** | `a".txt` | `a.txt` | The header puts the name in `"…"`. A quote would end it early. |
| **Empty / dot names** | ``, `.`, `..` | `file` | Avoids confusing or special names |
| **Very long names** | 5,000 characters | cut to 200, extension kept | Avoids huge headers and DB values |

`\p{Cntrl}` in the regex means "any control character" (line breaks, tabs, null bytes…).

---

## 5. Safe download headers

Even with all the checks above, you assume something might slip through. So the download tells the browser to be careful (*defense in depth*):

| Header | Protects against |
|---|---|
| `Content-Disposition: attachment` | The file opening **inside** the browser, on your site's address, where a script inside it could act like your site |
| `X-Content-Type-Options: nosniff` | The browser "guessing" that a `text/plain` file is really HTML and running it |
| `Content-Security-Policy: sandbox` | If it's opened anyway: no scripts, no forms, no plugins |
| `Cache-Control: no-store` | Shared caches (company proxies) keeping a copy of a private file, or serving it again after the limit |
| `Content-Type` from Tika | The uploader choosing a dangerous type like `text/html` |

---

## 6. CORS: what it is, and what it is NOT

**What it is:** a **browser** rule. JavaScript on website A can't read responses from server B unless server B says
"A is allowed". [WebConfig.java](../backend/src/main/java/com/example/fileshare/config/WebConfig.java) says: only `app.frontend-origin`
(`http://localhost:3000`) may call `/api/**`, only with `GET`, `POST`, `DELETE`, and only the headers `X-Delete-Code` and `Content-Type`.

**Preflight:** for a `DELETE` with a custom header, the browser first sends an `OPTIONS` request ("may I?").
Spring answers it from this configuration. Then the real request is sent.

**What it is NOT:** CORS is **not** security for your API. It only controls what *browsers* let *other websites' JavaScript* do.
**Postman, curl and scripts ignore CORS completely.** That's why everything works in Postman even without the frontend.
Your real protection is the code checks above.

---

## 7. Limits against "fill the disk" attacks

- **100 MB per file:** rejected by Spring before your code runs, and checked again in the service.
- **400 MB total:** `StorageQuota` refuses uploads that don't fit → 507.
- **`max-swallow-size=200MB`** ([application.properties:27](../backend/src/main/resources/application.properties#L27)): when a file is too big, Tomcat reads and throws away up to 200 MB so it can still send a proper 413, instead of cutting the connection.
- Files **expire** (max 7 days), and cleanup frees the space.

---

## 8. Ports and error messages

- [compose.yaml](../compose.yaml) binds every port to `127.0.0.1`. Your database is not reachable from other computers on your network. (A MongoDB without a password open to the internet is a classic data leak.)
- Errors return short, fixed messages written for users ("The limit is 100 MB per file."). No stack traces, class names or database details, which would help an attacker map your system.

---

## 9. What's missing (honest list, good for interviews)

| Missing | Risk | How to add |
|---|---|---|
| **Rate limiting** | Someone can try millions of codes, or upload non-stop | Limit requests per IP (Bucket4j, or at a gateway/nginx/Cloudflare) |
| **Virus scanning** | A real PDF can still contain malware | Scan uploads with ClamAV before they become downloadable |
| **HTTPS** | Codes and files travel unencrypted on `http://` | In production, put a reverse proxy (nginx, a load balancer) with TLS in front |
| **Accounts** | Anyone can upload (by design) | Login + per-user quotas, if the product needs it |
| **MongoDB password** | Fine on `127.0.0.1`, unsafe on a server | Enable auth, put the password in an environment variable or a secret store |

Saying *"here's what my project doesn't protect against yet, and how I'd add it"* is a strong interview signal.

---

## Break it

1. In `CodeGenerator`, change `LENGTH` to `1` (only 62 possible codes). Restart, then upload 70 small files in a loop:
   ```powershell
   1..70 | ForEach-Object { curl.exe -s -o NUL -w "%{http_code} " -F "file=@test.txt" http://localhost:8080/api/files }
   ```
   You'll see `201`s, then `500`s near the end: the retry loop gave up (`IllegalStateException`, not mapped in
   `GlobalExceptionHandler`, so Spring answers 500). This shows why the code space must be huge. Undo the change (the test links expire by themselves after 1 day).
2. Create a fake PDF: `Set-Content fake.pdf "hello"`. Upload it in Postman → 415 with *"Its name says PDF, but its content is plain text."*
3. Copy a real program: `Copy-Item C:\Windows\System32\notepad.exe .\notepad.pdf`. Upload → 415, *"…a Windows program."*
4. In Postman, upload a real `.txt` but change the file part's `Content-Type` to `application/pdf`. The download still says `text/plain`. Why?

---

## Checkpoint

1. Why `SecureRandom` and not `Random` for codes?
2. If the database leaks, why can't the attacker delete files?
3. Why is SHA-256 enough for delete codes, but passwords need bcrypt/Argon2?
4. Why can't the code trust the file name or the browser's `Content-Type`?
5. Why is an allowlist safer than a blocklist?
6. What is header injection, and which line stops it?
7. Does CORS protect your API from Postman or a script? What does it protect?
8. Name two things missing from this project's security, and how you'd add them.

<details>
<summary>Answers</summary>

1. `Random` is predictable from its earlier output. An attacker could predict other people's codes. `SecureRandom` can't be predicted.
2. Only the SHA-256 hash is stored, and a hash can't be reversed into the code.
3. Delete codes are long and random (~59 bits), so guessing is hopeless even with a fast hash. Human passwords are weak and guessable, so each guess must be made slow.
4. Both are chosen by the uploader. Only the content (magic bytes) shows what the file really is.
5. A blocklist always misses some dangerous type. An allowlist rejects everything unknown by default.
6. Putting a line break into a value that goes into a header, to create a fake extra header. `FileNames.clean` line 21 removes control characters.
7. No. Postman and scripts ignore CORS. CORS stops *other websites' JavaScript, in a visitor's browser* from reading your API's responses.
8. For example: rate limiting (Bucket4j or a gateway), virus scanning (ClamAV), HTTPS (TLS at a reverse proxy), MongoDB authentication.

</details>
