# SDK Session Persistence & Resume (GH-600 Domain 3)

Copilot SDK sessions can be persisted and resumed by reusing a stable `sessionId`. This lets an
agent continue the same logical task across processes instead of replaying a transcript from scratch.

> Snippets are adapted from the GH-600 Domain 3 study guide for illustration. Verify exact API
> signatures against the current Copilot SDK docs for your language.

## TypeScript

```ts
const client = new CopilotClient();
await client.start();

const session = await client.createSession({
  sessionId: "review-pr-42",
  model: "gpt-4.1",
});

await session.sendAndWait({ prompt: "Review this branch." });
await session.disconnect();

// Same id => the previous session state is restored.
const resumed = await client.resumeSession("review-pr-42");
```

## Python

```python
from copilot import CopilotClient, PermissionHandler

client = CopilotClient()
await client.start()

session = await client.create_session(
    on_permission_request=PermissionHandler.approve_all,
    model="gpt-4.1",
)

response = await session.send_and_wait({"prompt": "Summarize this repo."})
print(response.data.content)

await client.stop()
```

## What is and is not persisted

| Persisted with a stable `sessionId` | Not persisted |
|---|---|
| Conversation / session event history | Provider or API keys |
| Session metadata and checkpoints | In-memory tool state |
| Resumable execution position | Ephemeral process environment |

- A stable `sessionId` enables resume; a new id starts a fresh session.
- `disconnect()` keeps the session data so it can be resumed later.
- `deleteSession()` **permanently** deletes the session data — treat it as irreversible.
- On resume, re-verify branch/commit/memory before acting (see `DetectContextDriftUseCase`) because
  the repository may have changed since the snapshot was taken.

## Mapping to this repository

The pure-Kotlin equivalents demonstrate the same ideas without a network dependency:

- `SessionState` — the resumable snapshot (session id, branch, commit, memory revision, checkpoints).
- `RecordSessionCheckpointUseCase` — appends a reviewable checkpoint to durable state.
- `DetectContextDriftUseCase` — compares a snapshot against the current branch/commit/memory.
- `InMemorySessionStateRepository` — single-process persistence behind the `SessionStateRepository` port.
