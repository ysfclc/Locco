#!/usr/bin/env bash
set -euo pipefail

: "\${GH_TOKEN:?GH_TOKEN is required}"
: "\${GH_REPO:?GH_REPO is required}"
command -v gh >/dev/null
command -v git >/dev/null
command -v jq >/dev/null

expected_branches=(
  architecture/deep-product-audit
  ci/manual-versioned-release
  docs/direct-github-workflow
  docs/locco-post-v031-implementation-state
  docs/locco-post-v031-state-verified
  docs/locco-session-handoff
  docs/locco-v030-main-status
  feature/locco-capture-persistence-api
  feature/locco-capture-persistence-v1
  feature/locco-capture-validation-ffi
  feature/locco-capture-validation-ffi-v2
  feature/locco-evidence-inspector-search-v1
  feature/locco-evidence-records-v1
  feature/locco-explicit-capture-intent-v1
  feature/locco-observation-source-health-v1
  feature/locco-source-evidence-api
  feature/locco-visible-ui-evidence-v1
  fix/locco-capture-semantics-v1
  fix/locco-library-context-search-v1
  fix/locco-observer-permission-resume-v1
  product/locco-activity-sources-history-v1
  product/locco-app-source-discovery
  product/locco-core-first-slice
  product/locco-home-capture-ux
  product/locco-inspectable-notification-evidence
  product/locco-launcher-identity
  product/locco-native-workspace-v1
  product/locco-usage-lifecycle-reducer
  product/locco-usage-observation
)

default_branch="$(gh api "repos/\${GH_REPO}" --jq '.default_branch')"
[[ "\${default_branch}" == "main" ]] || {
  echo "Refusing to prune: default branch is \${default_branch}, not main." >&2
  exit 1
}

open_pr_count="$(gh api --paginate "repos/\${GH_REPO}/pulls?state=open&per_page=100" | jq -s 'add | length')"
[[ "\${open_pr_count}" == "0" ]] || {
  echo "Refusing to prune while \${open_pr_count} pull request(s) remain open." >&2
  exit 1
}

git fetch origin '+refs/heads/*:refs/remotes/origin/*' --prune --tags

branches_json="$(gh api --paginate "repos/\${GH_REPO}/branches?per_page=100" | jq -s 'add')"
actual_names="$(jq -r '.[].name' <<< "\${branches_json}" | sort)"
grep -Fxq "main" <<< "\${actual_names}" || {
  echo "The main branch is missing." >&2
  exit 1
}

while IFS= read -r name; do
  [[ -z "\${name}" || "\${name}" == "main" ]] && continue
  if ! printf '%s\n' "\${expected_branches[@]}" | grep -Fxq "\${name}"; then
    echo "Refusing to prune unexpected branch: \${name}" >&2
    exit 1
  fi
done <<< "\${actual_names}"

for branch in "\${expected_branches[@]}"; do
  entry="$(jq -c --arg name "\${branch}" '.[] | select(.name == $name)' <<< "\${branches_json}" || true)"
  [[ -z "\${entry}" ]] && continue
  protected="$(jq -r '.protected' <<< "\${entry}")"
  [[ "\${protected}" == "false" ]] || {
    echo "Refusing to delete protected branch: \${branch}" >&2
    exit 1
  }
done

tags_json="$(gh api --paginate "repos/\${GH_REPO}/git/matching-refs/tags/archive/" | jq -s 'add')"

# Phase 1: archive every branch tip. No branch is deleted in this phase.
for branch in "\${expected_branches[@]}"; do
  entry="$(jq -c --arg name "\${branch}" '.[] | select(.name == $name)' <<< "\${branches_json}" || true)"
  slug="\${branch//\//--}"
  prefix="refs/tags/archive/\${slug}-"

  if [[ -z "\${entry}" ]]; then
    archived_count="$(jq --arg prefix "\${prefix}" '[.[] | select(.ref | startswith($prefix))] | length' <<< "\${tags_json}")"
    [[ "\${archived_count}" -gt 0 ]] || {
      echo "Branch \${branch} is absent but has no archive tag." >&2
      exit 1
    }
    continue
  fi

  sha="$(jq -r '.commit.sha' <<< "\${entry}")"
  tag="archive/\${slug}-\${sha:0:12}"
  existing="$(jq -c --arg ref "refs/tags/\${tag}" '.[] | select(.ref == $ref)' <<< "\${tags_json}")"

  if [[ -n "\${existing}" ]]; then
    tag_sha="$(jq -r '.object.sha' <<< "\${existing}")"
  else
    if git show-ref --verify --quiet "refs/tags/\${tag}"; then
      local_sha="$(git rev-parse "\${tag}^{commit}")"
      [[ "\${local_sha}" == "\${sha}" ]] || {
        echo "Local archive tag \${tag} points to the wrong commit." >&2
        exit 1
      }
    else
      git tag "\${tag}" "\${sha}"
    fi
    git push origin "refs/tags/\${tag}"
    tag_sha="\${sha}"
  fi

  [[ "\${tag_sha}" == "\${sha}" ]] || {
    echo "Archive tag \${tag} does not preserve branch head \${sha}." >&2
    exit 1
  }
  echo "ARCHIVED \${branch} -> \${tag}"
done

# Refresh both inventories and verify every extant branch has an exact matching tag.
branches_json="$(gh api --paginate "repos/\${GH_REPO}/branches?per_page=100" | jq -s 'add')"
tags_json="$(gh api --paginate "repos/\${GH_REPO}/git/matching-refs/tags/archive/" | jq -s 'add')"
actual_names="$(jq -r '.[].name' <<< "\${branches_json}" | sort)"

while IFS= read -r name; do
  [[ -z "\${name}" || "\${name}" == "main" ]] && continue
  if ! printf '%s\n' "\${expected_branches[@]}" | grep -Fxq "\${name}"; then
    echo "A new unexpected branch appeared during archival: \${name}" >&2
    exit 1
  fi
done <<< "\${actual_names}"

for branch in "\${expected_branches[@]}"; do
  entry="$(jq -c --arg name "\${branch}" '.[] | select(.name == $name)' <<< "\${branches_json}" || true)"
  slug="\${branch//\//--}"
  prefix="refs/tags/archive/\${slug}-"

  if [[ -z "\${entry}" ]]; then
    archived_count="$(jq --arg prefix "\${prefix}" '[.[] | select(.ref | startswith($prefix))] | length' <<< "\${tags_json}")"
    [[ "\${archived_count}" -gt 0 ]] || {
      echo "Missing branch \${branch} has no verified archive tag." >&2
      exit 1
    }
    continue
  fi

  protected="$(jq -r '.protected' <<< "\${entry}")"
  [[ "\${protected}" == "false" ]] || {
    echo "Refusing to delete protected branch: \${branch}" >&2
    exit 1
  }
  sha="$(jq -r '.commit.sha' <<< "\${entry}")"
  tag="archive/\${slug}-\${sha:0:12}"
  tag_entry="$(jq -c --arg ref "refs/tags/\${tag}" '.[] | select(.ref == $ref)' <<< "\${tags_json}")"
  [[ -n "\${tag_entry}" ]] || {
    echo "Missing exact archive tag for \${branch}." >&2
    exit 1
  }
  tag_sha="$(jq -r '.object.sha' <<< "\${tag_entry}")"
  [[ "\${tag_sha}" == "\${sha}" ]] || {
    echo "Archive mismatch for \${branch}: expected \${sha}, found \${tag_sha}." >&2
    exit 1
  }
done

# Phase 2: delete only refs whose current SHA was just verified against its archive tag.
for branch in "\${expected_branches[@]}"; do
  entry="$(jq -c --arg name "\${branch}" '.[] | select(.name == $name)' <<< "\${branches_json}" || true)"
  [[ -z "\${entry}" ]] && continue
  sha="$(jq -r '.commit.sha' <<< "\${entry}")"
  git push origin --force-with-lease="refs/heads/\${branch}:\${sha}" --delete "\${branch}"
  echo "DELETED \${branch}; archive tag retained."
done

remaining="$(gh api --paginate "repos/\${GH_REPO}/branches?per_page=100" | jq -s 'add | map(.name) | sort | join("\n")')"
[[ "\${remaining}" == "main" ]] || {
  echo "Branch cleanup incomplete. Remaining branches:" >&2
  printf '%s\n' "\${remaining}" >&2
  exit 1
}

echo "Branch cleanup complete: main is the only branch; all historical branch heads are preserved as archive tags."
