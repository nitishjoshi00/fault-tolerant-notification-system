# Notes: what to do next

Start here when work goes on. Say: "read NOTES.md in the Kafka project and continue".

## Code review, started on 1 January 2027, on the branch `code-review`

The plan: audit and refactor, security, performance, automated tests. The page doesn't change. Nothing goes to Netlify until there are credits again.

Done:

- [x] A claim has an owner, so a consumer that hung too long can't release the claim of the next one (`claimed_by`)
- [x] The outbox empties at once. Before, it moved 100 tickets every 200 ms, less than the API accepts
- [x] An index for the nightly cleanup: 16 seconds before, 16 milliseconds after, for 2,000 of 200,000 messages
- [x] Metrics were reachable from outside through `/actuator;x/prometheus`. They have a closed port of their own now
- [x] Security headers in `deploy/Caddyfile`, local ports only for this computer, gauges for the outbox and the breakers
- [x] The red mark on `main` came from a colour check that was too quick for a busy machine
- [x] Step 12 in `docs/learn.md` has the questions and answers about all of this

Still to do, in this order:

- [ ] Both jobs green on the branch (the tests can only run on GitHub, or on a computer with Java 25 and Docker)
- [ ] Run the workflow "Load test" on the branch. Before the change the longest wait in the outbox was 2617 ms at 428 messages a second. Put both numbers into the README
- [ ] Merge `code-review` into `main`
- [ ] When Netlify has credits again: put the folder `web/` up once more, because the page shows pieces of the code and three of them have changed

Ideas for later are in `docs/scaling.md`. The first one, for a provider that is away for ten minutes, is the most useful.

Only Nitish can do this: switch on Dependabot alerts (Settings, Advanced Security). They are off.
