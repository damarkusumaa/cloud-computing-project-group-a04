# Helper bersama untuk sinkronisasi monorepo GitHub <-> Gitea lokal.
# Kompatibel dengan Windows PowerShell 5.1 dan PowerShell 7.
$ErrorActionPreference = 'Continue'

$RepoRoot   = (git rev-parse --show-toplevel).Trim()
$EnvFile    = Join-Path $RepoRoot 'automation/common-infra/infrastructure/.env'
$GiteaBase  = 'http://127.0.0.1:3001'
$AppPrefix    = 'source'
$GitopsPrefix = 'deployment/gitops'

# Kredensial Gitea dibaca dari .env lokal (di-.gitignore), default akun kelas student/student.
$GiteaUser = 'student'; $GiteaPass = 'student'
if (Test-Path $EnvFile) {
  foreach ($line in Get-Content $EnvFile) {
    if ($line -match '^\s*GITEA_STUDENT_USER=(.*)$')     { $GiteaUser = $matches[1].Trim() }
    if ($line -match '^\s*GITEA_STUDENT_PASSWORD=(.*)$') { $GiteaPass = $matches[1].Trim() }
  }
}
$AuthB64    = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("$GiteaUser`:$GiteaPass"))
$AuthHeader = "http.extraHeader=Authorization: Basic $AuthB64"

function Invoke-Git {
  # Menjalankan git dan berhenti bila exit code != 0.
  param([Parameter(ValueFromRemainingArguments = $true)][string[]]$GitArgs)
  & git @GitArgs
  if ($LASTEXITCODE -ne 0) { throw "git $($GitArgs -join ' ') gagal (exit $LASTEXITCODE)" }
}

function Invoke-GiteaGit {
  # Seperti Invoke-Git, tetapi menyertakan header Basic Auth Gitea (tidak disimpan ke .git/config).
  param([Parameter(ValueFromRemainingArguments = $true)][string[]]$GitArgs)
  & git -c $AuthHeader @GitArgs
  if ($LASTEXITCODE -ne 0) { throw "git $($GitArgs -join ' ') gagal (exit $LASTEXITCODE)" }
}

function Assert-CleanMain {
  Set-Location $RepoRoot
  $branch = (git rev-parse --abbrev-ref HEAD).Trim()
  if ($branch -ne 'main') { throw "Harus berada di branch 'main' (sekarang: $branch). Merge PR di GitHub dulu, lalu 'git checkout main; git pull'." }
  if (git status --porcelain) { throw 'Working tree belum bersih. Commit atau stash perubahan dulu.' }
}

function Ensure-GiteaRemotes {
  $remotes = git remote
  if ($remotes -notcontains 'gitea-app')    { Invoke-Git remote add gitea-app    "$GiteaBase/$GiteaUser/capstone-app.git" }
  if ($remotes -notcontains 'gitea-gitops') { Invoke-Git remote add gitea-gitops "$GiteaBase/$GiteaUser/capstone-gitops.git" }
}
