<#
.SYNOPSIS
  Mengirim isi monorepo (GitHub = sumber kebenaran) ke dua repo Gitea lokal:
    source/            -> student/capstone-app     (memicu Gitea Actions CI)
    deployment/gitops/ -> student/capstone-gitops  (dibaca Argo CD)

.PARAMETER Init
  Hanya untuk pertama kali, setelah scripts/bootstrap-project.ps1 dijalankan.
  Menimpa (force) commit template awal di Gitea dengan isi monorepo.

.PARAMETER PushOrigin
  Setelah sinkronisasi, push commit sinkronisasi (rejoin/merge CI) kembali ke GitHub.

.EXAMPLE
  pwsh automation/sync/push-to-gitea.ps1 -Init -PushOrigin
  pwsh automation/sync/push-to-gitea.ps1 -PushOrigin
#>
param([switch]$Init, [switch]$PushOrigin)
. "$PSScriptRoot/_gitea.ps1"

Assert-CleanMain
Ensure-GiteaRemotes
$force = @(); if ($Init) { $force = @('--force') }

# 1) Ambil commit "deploy: <sha>" yang dibuat CI di repo gitops, supaya push berikutnya fast-forward.
if (-not $Init) {
  Write-Host '== [1/3] Menarik commit CI dari Gitea capstone-gitops ==' -ForegroundColor Cyan
  Invoke-GiteaGit fetch gitea-gitops main
  Invoke-GiteaGit subtree pull --prefix=$GitopsPrefix gitea-gitops main -m 'sync: merge CI deploy commits from Gitea capstone-gitops'
}

# 2) Aplikasi: split folder source/ menjadi histori tersendiri, lalu push ke Gitea capstone-app.
Write-Host '== [2/3] source/ -> Gitea capstone-app (memicu CI) ==' -ForegroundColor Cyan
$appSha = (git subtree split --prefix=$AppPrefix HEAD 2>$null | Select-Object -Last 1).Trim()
if (-not $appSha) { throw 'subtree split source/ gagal' }
Invoke-GiteaGit push @force gitea-app "${appSha}:refs/heads/main"

# 3) GitOps: split dengan --rejoin agar commit CI bisa di-merge balik pada sinkronisasi berikutnya.
Write-Host '== [3/3] deployment/gitops/ -> Gitea capstone-gitops ==' -ForegroundColor Cyan
$gitopsSha = (git subtree split --prefix=$GitopsPrefix --rejoin HEAD 2>$null | Select-Object -Last 1).Trim()
if (-not $gitopsSha) { throw 'subtree split deployment/gitops/ gagal' }
Invoke-GiteaGit push @force gitea-gitops "${gitopsSha}:refs/heads/main"

if ($PushOrigin) {
  Write-Host '== Push commit sinkronisasi ke GitHub (origin) ==' -ForegroundColor Cyan
  Invoke-Git push origin main
} else {
  Write-Host 'Catatan: jalankan "git push origin main" agar commit sinkronisasi juga ada di GitHub.' -ForegroundColor Yellow
}
Write-Host "Selesai. capstone-app@$($appSha.Substring(0,12))  capstone-gitops@$($gitopsSha.Substring(0,12))" -ForegroundColor Green
Write-Host "Pantau CI: $GiteaBase/$GiteaUser/capstone-app/actions"
