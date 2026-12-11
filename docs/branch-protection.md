# Branch protection for `main`

These settings are applied once by the repository owner in GitHub. They are what makes the
"no direct pushes to main" rule real instead of a promise.

## Steps

1. Open **Settings → Branches → Add branch protection rule**.
2. Branch name pattern: the protected branch. The repository default is currently
   `feat/m1-foundation`; once M1 is merged, use `main`. If the team keeps both during the
   transition, add one rule per branch.
3. Enable:
   - **Require a pull request before merging**
     - Required approvals: **1**
     - **Dismiss stale pull request approvals when new commits are pushed**
   - **Require status checks to pass before merging**
     - Required check: **backend (Java 25)** (the job name in `.github/workflows/build.yml`)
     - **Require branches to be up to date before merging**
   - **Require conversation resolution before merging**
   - **Do not allow bypassing the above settings**
4. Leave **Allow force pushes** and **Allow deletions** disabled.
5. Under **Settings → General → Pull Requests**, allow **Merge commit** only. Disable *Squash merging* and
   *Rebase merging*, because the team plan merges with merge commits.

## Verify it works

- Open a PR from any `feat/*` branch and confirm the green `backend (Java 25)` check appears.
- Confirm the **Merge** button is disabled until one review is approved.
- Try `git push origin feat/m1-foundation` (or `main`) from a local clone: GitHub must reject it
  when protection is on.

## If the check never appears

The check name only exists after the workflow has run at least once. Push the branch, let the workflow
finish, then add `backend (Java 25)` to the required checks list.

## Merge order used by the team

| Merge | What must be in `main` | Who is unblocked |
| --- | --- | --- |
| 1 | M1 foundation | Everyone starts real coding |
| 2 | M2 AI engine | Sarosh (S2), Zain (Z2), Mudassar (M3) |
| 3 | S1 classroom sync | Sarosh (S2, S3), Mudassar (M4) |
| 4 | S2 notes and Z2 job finder | Zain (Z4), Mudassar (M3 with real notes) |
