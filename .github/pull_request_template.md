# Pull request

## What changed

<!-- One or two sentences. Include the step ID from the team plan (for example Z1). -->

Step ID:

## Checklist

- [ ] I branched from the latest `main` (or from the owner branch named in the team plan) and did not commit to `main`.
- [ ] I only edited my own packages (`common/ ai/ quiz/ solver/` = Mudassar, `classroom/ assignment/ notes/` = Sarosh, `auth/ job/ notification/ dashboard/` = Zain).
- [ ] `./mvnw clean verify` passes locally.
- [ ] New behaviour has tests, and the tests fail without the production code.
- [ ] No secrets, API keys, passwords, `.env` files or `data/` contents are committed.
- [ ] I updated `README.md` / `CHANGELOG.md` when the public behaviour changed.
- [ ] I threaded my branch into the code that needs it and told the group chat what is now available.

## How to test

<!-- Commands or HTTP requests a reviewer can run. -->

## Reviewer

Review ring: Mudassar reviews Zain, Zain reviews Sarosh, Sarosh reviews Mudassar. Merge with a **merge commit** (never squash).
