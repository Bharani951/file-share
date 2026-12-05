# 02 · Spring Boot basics, using only this project

**Goal:** you know what happens when the app starts, how the classes find each other,
what each layer does, and what **every annotation** in this project means.

---

## 1. What happens when you run the app

You run `.\mvnw.cmd spring-boot:run`. Here is what happens, in order:

```
 1. main() runs                               FileshareApplication.java
 2. Spring scans packages for annotated       @Component, @Service, @RestController,
    classes                                   @Configuration in com.example.fileshare.*
 3. Reads application.properties              → fills AppProperties
 4. Creates each object ("bean") and gives    ShareService gets its 9 dependencies
    it what it needs (dependency injection)
 5. Connects to MongoDB, creates indexes      @Indexed, @CompoundIndex (because auto-index-creation=true)
 6. Starts Tomcat on port 8080                ready for HTTP requests
 7. Schedules CleanupJob                      first run after 30 s, then 10 min after each run ends
```

Look at [FileshareApplication.java](../backend/src/main/java/com/example/fileshare/FileshareApplication.java):

```java
@SpringBootApplication        // = turn on auto-configuration + scan this package and below
@ConfigurationPropertiesScan  // find @ConfigurationProperties classes (AppProperties)
@EnableScheduling             // make @Scheduled methods actually run (CleanupJob)
public class FileshareApplication {
    public static void main(String[] args) {
        SpringApplication.run(FileshareApplication.class, args);
    }
}
```

**Important:** Spring scans only `com.example.fileshare` **and its sub-packages**. A class in another package would be ignored.

---

## 2. Beans and dependency injection (the most important idea in Spring)

### What is a bean?

A **bean** is an object that **Spring creates and manages** for you. Classes marked with
`@Component`, `@Service`, `@RestController` or `@Configuration`, and methods marked `@Bean`, become beans.

By default Spring makes **exactly one** of each (a *singleton*) and shares it everywhere.

### What is dependency injection?

Look at the constructor of [ShareService.java](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L56-L68):

```java
public ShareService(ShareRepository repository, MongoTemplate mongo, GridFsTemplate gridFs,
                    FileTypeChecker typeChecker, StorageQuota quota, CodeGenerator codes,
                    DeleteCodes deleteCodes, Clock clock, AppProperties app) { ... }
```

`ShareService` never writes `new FileTypeChecker()` or `new StorageQuota()`. It **asks** for them in its constructor.
Spring sees the constructor, finds (or first creates) each bean, and passes them in. This is
**constructor injection**.

```
                       Spring creates these first ...
   ┌───────────────┐  ┌──────────────┐  ┌─────────┐  ┌───────┐  ┌───────────────┐
   │FileTypeChecker│  │ StorageQuota │  │  Clock  │  │  ...  │  │ AppProperties │
   └──────┬────────┘  └──────┬───────┘  └────┬────┘  └───┬───┘  └──────┬────────┘
          └──────────────────┴───────────────┼───────────┴─────────────┘
                                             ▼
                                   ┌───────────────────┐
                                   │   ShareService    │  ... then passes them into this constructor
                                   └─────────┬─────────┘
                                             ▼
                          ┌──────────────────┴──────────────┐
                          │ ShareController     CleanupJob  │  both receive the SAME ShareService
                          └─────────────────────────────────┘
```

### Why not just use `new`?

| Benefit | Example in this project |
|---|---|
| **Swap things in tests** | Tests can give `ShareService` a fake `Clock` that you move forward by hand, so "expires in 1 hour" is tested in milliseconds. See [ClockConfig.java](../backend/src/main/java/com/example/fileshare/config/ClockConfig.java). |
| **One shared instance** | One `Tika`, one `SecureRandom`, one MongoDB connection pool, not one per request. |
| **Spring wires it all** | You don't have to remember the order to create 15 objects. |

### Danger: beans are shared between all requests

Because there is only **one** `ShareService` and Tomcat runs many requests at the same time on
different threads, a bean **must not keep per-request data in its fields**. Look: every field in
`ShareService` is `private final` and holds only other beans. No "current file" or "current user" field.
That's on purpose. ([06-concurrency.md](06-concurrency.md) goes deeper.)

---

## 3. The layers

```
   HTTP request
        │
        ▼
 ┌──────────────────────┐   Knows HTTP: URLs, headers, status codes, JSON.
 │ ShareController      │   No business rules.  ("Turns HTTP into service calls")
 └──────────┬───────────┘
            │ calls Java methods, gets Java objects back (or an exception)
            ▼
 ┌──────────────────────┐   Knows the RULES: limits, expiry, quotas, security.
 │ ShareService         │   Knows NOTHING about HTTP status codes.
 │ + helpers:           │   FileTypeChecker, StorageQuota, CodeGenerator, DeleteCodes, FileNames
 └──────────┬───────────┘
            │
            ▼
 ┌──────────────────────┐   Knows how to read and write MongoDB.
 │ ShareRepository      │
 │ MongoTemplate        │
 │ GridFsTemplate       │
 └──────────┬───────────┘
            ▼
         MongoDB

 Errors travel back up as exceptions ──▶ GlobalExceptionHandler turns them into HTTP error responses
```

Read the comments at the top of the classes. They say exactly this:
- [ShareController.java:30](../backend/src/main/java/com/example/fileshare/share/ShareController.java#L30): *"Turns HTTP into service calls and results into HTTP. No business rules here."*
- [ShareService.java:27](../backend/src/main/java/com/example/fileshare/share/ShareService.java#L27): *"All the rules about shared files. Knows nothing about HTTP status codes."*

**Why separate them?** Each class has one job, so it's easier to read, test and change.
If you later add a command-line tool or a different API, you reuse `ShareService` unchanged.

---

## 4. File map: every file and its one job

### `config/`: settings and setup
| File | Job |
|---|---|
| [AppProperties.java](../backend/src/main/java/com/example/fileshare/config/AppProperties.java) | Holds your own settings (`app.*`) from `application.properties` |
| [ClockConfig.java](../backend/src/main/java/com/example/fileshare/config/ClockConfig.java) | Provides the `Clock` bean (real UTC time; tests can replace it) |
| [WebConfig.java](../backend/src/main/java/com/example/fileshare/config/WebConfig.java) | CORS: lets only your frontend call the API from a browser |

### `common/`: not specific to file sharing
| File | Job |
|---|---|
| [PingController.java](../backend/src/main/java/com/example/fileshare/common/PingController.java) | `GET /api/ping` → `{"status":"ok"}`, proves the backend is alive |
| [GlobalExceptionHandler.java](../backend/src/main/java/com/example/fileshare/common/GlobalExceptionHandler.java) | Turns exceptions into clean JSON errors with the right status code |

### `share/`: the feature
| File | Job |
|---|---|
| [ShareController.java](../backend/src/main/java/com/example/fileshare/share/ShareController.java) | The 4 HTTP endpoints |
| [ShareService.java](../backend/src/main/java/com/example/fileshare/share/ShareService.java) | All business rules: upload, info, download, delete, cleanup |
| [Share.java](../backend/src/main/java/com/example/fileshare/share/Share.java) | The shape of one link's document in MongoDB |
| [ShareStatus.java](../backend/src/main/java/com/example/fileshare/share/ShareStatus.java) | `ACTIVE`, `EXPIRED`, `DELETED` |
| [ShareRepository.java](../backend/src/main/java/com/example/fileshare/share/ShareRepository.java) | Simple DB access (`findByCode`, `insert`) |
| [StorageQuota.java](../backend/src/main/java/com/example/fileshare/share/StorageQuota.java) | Keeps total storage under 400 MB, safely |
| [FileTypeChecker.java](../backend/src/main/java/com/example/fileshare/share/FileTypeChecker.java) | Checks what a file really is (Tika) |
| [FileNames.java](../backend/src/main/java/com/example/fileshare/share/FileNames.java) | Makes file names safe |
| [CodeGenerator.java](../backend/src/main/java/com/example/fileshare/share/CodeGenerator.java) | Random 10-character link codes |
| [DeleteCodes.java](../backend/src/main/java/com/example/fileshare/share/DeleteCodes.java) | Secret delete codes + hashing + safe comparison |
| [ExpiryOption.java](../backend/src/main/java/com/example/fileshare/share/ExpiryOption.java) | Allowed expiry values: `1h`, `1d`, `7d` |
| [DownloadLimit.java](../backend/src/main/java/com/example/fileshare/share/DownloadLimit.java) | Allowed limits: `1`, `5`, `unlimited` |
| [CleanupJob.java](../backend/src/main/java/com/example/fileshare/share/CleanupJob.java) | Runs cleanup every 10 minutes |
| `*Exception.java` (7 files) | One exception per kind of failure, each mapped to one status code |
| [dto/UploadResponse.java](../backend/src/main/java/com/example/fileshare/share/dto/UploadResponse.java) | JSON sent back after upload |
| [dto/ShareInfoResponse.java](../backend/src/main/java/com/example/fileshare/share/dto/ShareInfoResponse.java) | JSON sent back for file info |

**DTO** = *Data Transfer Object*: a class whose only job is to be the JSON you send. Why not send `Share` directly?
Because `Share` contains `deleteCodeHash`, `gridFsId` and internal IDs. **Never send internal fields to users.**
The DTO picks exactly what's safe to show.

---

## 5. Every annotation in this project

### Startup and beans
| Annotation | Meaning | Where |
|---|---|---|
| `@SpringBootApplication` | Auto-configuration + scan this package for beans | `FileshareApplication` |
| `@ConfigurationPropertiesScan` | Find classes with `@ConfigurationProperties` | `FileshareApplication` |
| `@EnableScheduling` | Make `@Scheduled` methods run | `FileshareApplication` |
| `@Component` | "Spring, create one of these and manage it" | `FileTypeChecker`, `StorageQuota`, `CodeGenerator`, `DeleteCodes`, `CleanupJob` |
| `@Service` | Same as `@Component`, but the name says "business logic" | `ShareService` |
| `@Configuration` | A class that sets things up (holds `@Bean` methods or settings) | `ClockConfig`, `WebConfig` |
| `@Bean` | "The object this method returns is a bean" | `ClockConfig.clock()` |
| `@ConfigurationProperties(prefix = "app")` | Fill this record from properties starting with `app.` | `AppProperties` |

### Web (HTTP)
| Annotation | Meaning | Where |
|---|---|---|
| `@RestController` | A controller whose return values become JSON (= `@Controller` + `@ResponseBody`) | `ShareController`, `PingController` |
| `@RequestMapping("/api/files")` | Every URL in this class starts with `/api/files` | `ShareController` |
| `@PostMapping(consumes = MULTIPART_FORM_DATA_VALUE)` | Handle `POST`, only for multipart form uploads | `upload` |
| `@GetMapping("/{code}")` | Handle `GET`; `{code}` is a variable part of the URL | `info`, `download`, `ping` |
| `@DeleteMapping("/{code}")` | Handle `DELETE` | `delete` |
| `@RequestPart("file")` | Take the uploaded file named `file` from the form | `upload` |
| `@RequestParam(defaultValue = "1d")` | Take a form/query field; use the default if missing | `upload` (`expiry`, `maxDownloads`) |
| `@PathVariable` | Take the `{code}` part of the URL | `info`, `download`, `delete` |
| `@RequestHeader("X-Delete-Code")` | Take a value from a request header; 400 if missing | `delete` |
| `@ResponseStatus(HttpStatus.NO_CONTENT)` | Answer 204 instead of 200 | `delete` |
| `@RestControllerAdvice` | This class handles exceptions for **all** controllers | `GlobalExceptionHandler` |
| `@ExceptionHandler(X.class)` | "When exception X escapes a controller, run this method" | `GlobalExceptionHandler` |

### Scheduling
| Annotation | Meaning | Where |
|---|---|---|
| `@Scheduled(initialDelayString = …, fixedDelayString = …)` | Run this method on a timer: first after 30 s, then 10 min **after each run finishes** | `CleanupJob.run` |

### MongoDB mapping
| Annotation | Meaning | Where |
|---|---|---|
| `@Document("shares")` | Objects of this class are stored in the `shares` collection | `Share` |
| `@Id` | This field is the document's `_id` | `Share.id` |
| `@Indexed(unique = true)` | Create an index; MongoDB refuses duplicates | `Share.code` |
| `@Indexed` | Create a normal index for fast lookups | `Share.gridFsId` |
| `@Indexed(expireAfterSeconds = …)` | **TTL index**: MongoDB deletes the document that long after this date | `Share.closedAt` |
| `@CompoundIndex(def = "{'status': 1, 'expiresAt': 1}")` | One index on two fields together | `Share` (class level) |

### Tests
| Annotation | Meaning | Where |
|---|---|---|
| `@SpringBootTest` | Start the whole app for this test | `FileshareApplicationTests` |
| `@Import(TestcontainersConfiguration.class)` | Also load this test configuration | `FileshareApplicationTests` |
| `@TestConfiguration` | A `@Configuration` used only in tests | `TestcontainersConfiguration` |
| `@ServiceConnection` | "Connect the app to this container automatically" (no URI needed) | `TestcontainersConfiguration` |
| `@Test` | A test method | `FileshareApplicationTests` |

---

## 6. Configuration: from `application.properties` to Java

Open [application.properties](../backend/src/main/resources/application.properties) and [AppProperties.java](../backend/src/main/java/com/example/fileshare/config/AppProperties.java) side by side.

```
application.properties                        AppProperties record
──────────────────────                        ────────────────────
app.frontend-origin=http://localhost:3000  →  String    frontendOrigin
app.max-file-size=100MB                    →  DataSize  maxFileSize      ("100MB" understood)
app.total-storage=400MB                    →  DataSize  totalStorage
app.allowed-extensions=pdf,jpg,...         →  List<String> allowedExtensions
app.orphan-age=PT1H                        →  Duration  orphanAge        (ISO-8601: PT1H = 1 hour)
```

- **kebab-case → camelCase:** `max-file-size` becomes `maxFileSize` automatically.
- **Durations:** `PT10M` = 10 minutes, `PT30S` = 30 seconds, `PT1H` = 1 hour (P = period, T = time part).
- **Placeholders:** `spring.servlet.multipart.max-file-size=${app.max-file-size}` reuses your value, so the limit is set in **one** place.
- **Environment variables override the file.** In Docker, `SPRING_MONGODB_URI` replaces `spring.mongodb.uri`
  (uppercase, dots become underscores). That's how [compose.yaml](../compose.yaml#L17) points the backend at the `mongo` container.

**Two properties that are not in `AppProperties`:** `app.cleanup-interval` and `app.cleanup-initial-delay` are read
directly by `@Scheduled` using `${...}`.

---

## 7. How Java objects become JSON, and errors become HTTP

**Success:** the controller returns a `record`. Spring uses the **Jackson** library to turn each field into JSON.
An `Instant` becomes text like `"2026-11-30T10:15:00Z"`. A `null` stays `null` (for example `maxDownloads` for unlimited).

**Failure:** the service throws, for example, `ShareGoneException`. It flies up through the controller.
`GlobalExceptionHandler` catches it and returns a **ProblemDetail** (a standard error format, RFC 9457):

```json
{
  "type": "about:blank",
  "title": "Link expired",
  "status": 410,
  "detail": "The link 'aB3xK9mQ2z' has expired and the file was deleted",
  "instance": "/api/files/aB3xK9mQ2z"
}
```

The service never writes `return 410`. It throws a **meaningful exception**, and one place decides the status code.
The full list of exceptions → codes is in [04-request-flows.md](04-request-flows.md#error-table).

---

## Break it (then undo with `git checkout -- <file>`)

1. Remove `@Service` from `ShareService`. Start the app. Read the error: *"…required a bean of type ShareService that could not be found."* Now you know what `@Service` does.
2. Remove `@EnableScheduling`. Start the app and wait 1 minute. Cleanup never runs. (Add a `log.info` at the start of `CleanupJob.run` first, so you can see it running when it's back.)
3. Change `app.max-file-size=100MB` to `1MB`. Restart. Upload a 2 MB file in Postman → **413**. Notice you changed **one** line and both checks followed.
4. In `ShareController.info`, return `shares.info(code)` (the `Share` itself) instead of the DTO. Call it in Postman. See `deleteCodeHash` and `gridFsId` leak into the JSON. That's why DTOs exist.

---

## Checkpoint

1. What is a bean? How many `ShareService` objects exist while the app runs?
2. Why does `ShareService` ask for `Clock` instead of calling `Instant.now()`?
3. Why must a bean like `ShareService` not store "the current file" in a field?
4. `ShareService` never mentions status code 410. So how does the user get a 410?
5. What's the difference between `@Component` and `@Service`?
6. What does `PT10M` mean?
7. Why does the API return `ShareInfoResponse` and not `Share`?

<details>
<summary>Answers</summary>

1. An object Spring creates and manages. Exactly **one** `ShareService` (singleton), shared by the controller and the cleanup job.
2. So tests can pass in a fake clock and "jump" time forward. It also keeps all classes using the same time source.
3. Many requests run at the same time on different threads using the same object. One request would overwrite another's data.
4. The service throws `ShareGoneException`. `GlobalExceptionHandler.gone()` catches it and returns a ProblemDetail with status 410.
5. Technically the same. `@Service` tells the reader "this holds business logic".
6. A duration of 10 minutes (ISO-8601).
7. `Share` contains internal and secret fields (`deleteCodeHash`, `gridFsId`, `id`). The DTO exposes only what the user should see.

</details>
