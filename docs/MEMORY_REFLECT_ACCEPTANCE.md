# Memory Reflect device acceptance checklist

Run on a test profile with non-sensitive synthetic facts/events and an explicitly selected provider.

- [ ] Ask an ordinary fact question; confirm the Agent uses ordinary memory recall and does not invoke `memory_reflect`.
- [ ] Ask for a cross-time synthesis explicitly; confirm one `memory_reflect` invocation produces cited claims and no second model call is used to rewrite its result.
- [ ] In a read-only character scope, scheduled task, manual compaction, or background operation, confirm `memory_reflect` is unavailable/rejected.
- [ ] With remote `reflect_remote_events` off, confirm no companion-event body or event-supported fact is sent to the remote provider; directly user-supported facts may be used.
- [ ] Turn remote event consent on for the current owner and an event domain; confirm only current, enabled, unexpired owner events can be used.
- [ ] Revoke remote event consent while a request is blocked; confirm event claims are dropped and no unsupported answer remains.
- [ ] Withdraw a domain or let a source expire; confirm source cleanup runs before candidate selection and stale references do not appear.
- [ ] Cause a provider timeout/error or malformed response; confirm a clear insufficient/failure result and no persisted Reflect answer, claim, summary, or injection record.
- [ ] Repeat the tool call in the same logical chat task; confirm no second provider completion. Send a distinct user message; confirm a fresh invocation is allowed.
- [ ] Check provider request logs/usage for one Reflect completion, no tools/hosted search/custom body, and record latency/token usage for product review.
- [ ] Restart the app and inspect memory/audit screens; confirm no Reflect-generated text survived restart.
