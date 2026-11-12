<#
.SYNOPSIS
  Menarik commit "deploy: <sha>" yang dibuat CI di Gitea capstone-gitops ke folder deployment/gitops/
  di monorepo, supaya GitHub juga punya riwayat deployment (bukti traceability milestone 05).

.EXAMPLE
  pwsh automation/sync/pull-from-gitea.ps1 -PushOrigin
#>
param([switch]$PushOrigin)
. "$PSScriptRoot/_gitea.ps1"

Assert-CleanMain
Ensure-GiteaRemotes
Invoke-GiteaGit fetch gitea-gitops main
Invoke-GiteaGit subtree pull --prefix=$GitopsPrefix gitea-gitops main -m 'sync: merge CI deploy commits from Gitea capstone-gitops'
git log --oneline -5 -- $GitopsPrefix
if ($PushOrigin) { Invoke-Git push origin main }
