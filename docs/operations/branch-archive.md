# Historical branch archive

The Locco implementation stack is consolidated on `main`. The branch archive workflow is a one-time, guarded cleanup for the 29 historical branch refs present on 2026-12-06.

Before deleting any branch ref, the workflow creates and verifies a lightweight tag at that exact branch head. The tag pattern is:

`archive/<branch-name-with-slashes-replaced-by-double-hyphens>-<12-character-commit-sha>`

For example, `feature/locco-source-evidence-api` is archived under a tag beginning with `archive/feature--locco-source-evidence-api-`.

The workflow refuses to prune if:
- `main` is not the repository default branch
- any pull request remains open
- an unexpected branch appears
- a non-main branch is protected
- a branch head has no matching archive tag
- a branch head changes after its archive tag is verified

To restore a historical branch, fetch tags and create a branch at its archive tag:

```bash
git fetch origin --tags
git branch feature/locco-source-evidence-api archive/feature--locco-source-evidence-api-<sha12>
```

Archive tags preserve the exact old branch tips, including superseded implementations and architecture proposals. Only the consolidated implementation on `main` is the active product.
