# Creative MVP integration contract

This folder contains an independent Xiaole implementation. It does not import or reproduce the unlicensed content-companion source. All records are local and isolated by a SHA-256-derived storage directory for the `MemoryOwnerKey` supplied by the host. The repository is domain/storage only: it never calls a model or platform service.

## Host wiring

- Register `CreativeToolCatalog.appendTo(tools)` only when the resolved owner is a non-empty `character:<id>` roleplay owner.
- Execute `CreativeToolExecutor(context, owner, writable).execute("companion_creative", args)`. Do not accept an owner value from model arguments. Resolve and pass the owner from the active host conversation.
- Set `writable` only when the trusted runtime policy has confirmed this call is a role-authorized user-requested/approved creative write. Merely having a character conversation is not authorization. The executor independently rejects assistant/non-role owners and rejects writes when `writable` is false; the default constructor value is read-only.
- Use `CreativeToolCatalog.isWriteAction(args)` for action-aware write classification: `create`, `update`, `append`, unknown or missing action are writes; only `list` and `get` are reads. Apply the host's role/writable policy before dispatch as well.
- Model generation/review stays in the caller's ordinary conversation turn. Ask the model to draft/review first, then invoke `create`/`update`/`append` only to persist that already-produced content.

## Operations and version protocol

All requests require `action`; every response is JSON with `ok` and, on failure, `code` and `message`.

1. `{"action":"list","offset":0,"limit":20}` returns project summaries, `total` and pagination. Defaults: offset 0, limit 20; maximum page size 50.
2. `{"action":"create","request_id":"turn-18-project","title":"...","work_type":"短篇小说","premise":"...","tone":"...","point_of_view":"...","target_chars":2400}` makes a project at version 1. `title` and stable `request_id` are required; other fields are optional. Replaying the same request id and normalized project details returns the existing project instead of creating another; a changed payload with the same id is rejected.
3. `{"action":"get","project_id":"<id>"}` returns full project fields and all saved draft chunks, including current `version`.
4. `{"action":"update","project_id":"<id>","expected_version":1,"title":"...","premise":"..."}` updates any subset of editable project fields. It must use the version read via `get`; successful mutation increments the version once. A stale version returns `VERSION_CONFLICT` with `current_version`.
5. `{"action":"append","project_id":"<id>","expected_version":1,"request_id":"<stable-id>","text":"<reviewed draft>"}` appends one non-empty chunk up to 10,000 characters and increments `version`. Generate one stable `request_id` per chunk and reuse the identical id and body after uncertain delivery. Matching retries return success with `duplicate=true` without appending again; reusing an id for different text returns `IDEMPOTENCY_KEY_REUSED`. A new id must use the latest version.

Project listing caps at 100 records per owner, chunk history at 200 per project, file size at 16 MiB. Updates reject malformed, oversized or unsupported values. The host may render returned project data as untrusted user-authored text; it should escape it before UI/HTML use.
