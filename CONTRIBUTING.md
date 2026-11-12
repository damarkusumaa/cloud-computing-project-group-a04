# Alur Kerja Tim A04

## Branch & PR (GitHub)

1. `git checkout main; git pull`
2. `git checkout -b feat/<area>-<singkat>` (contoh: `feat/order-reservation`, `ops/grafana-dashboard`)
3. Commit kecil dengan pesan jelas: `feat(order): atomic quota reservation`, `test(payment): idempotent callback`,
   `ops(gitops): add startupProbe`, `docs(evidence): M03 QS-02`.
4. Push branch dan buka **Pull Request** ke `main`. Minimal **1 reviewer** dari anggota lain.
5. Merge (squash atau merge commit) setelah review.

> Riwayat commit/PR ini adalah bukti kontribusi individu yang diminta guideline. Usahakan setiap anggota
> punya commit di area kode, ops, dan evidence.

## Deploy ke infra lokal (dilakukan oleh yang menjalankan infra)

```powershell
git checkout main; git pull
pwsh automation/sync/push-to-gitea.ps1 -PushOrigin
```

Skrip ini:
1. menarik commit `deploy: <sha>` dari Gitea `capstone-gitops` (dibuat CI) ke `deployment/gitops/`,
2. mengirim `source/` ke Gitea `capstone-app` → memicu Gitea Actions,
3. mengirim `deployment/gitops/` ke Gitea `capstone-gitops` → dibaca Argo CD,
4. mendorong commit sinkronisasi kembali ke GitHub.

Setelah CI selesai dan Argo CD sync, tarik riwayat deploy ke GitHub:

```powershell
pwsh automation/sync/pull-from-gitea.ps1 -PushOrigin
```

### Aturan penting

- **Jangan edit langsung di Gitea.** GitHub adalah sumber kebenaran; edit di Gitea akan tertimpa atau konflik.
- **Jangan ubah `newTag` di `deployment/gitops/overlays/dev/kustomization.yaml` secara manual**, itu milik CI.
  Kalau terjadi konflik di file ini saat sinkronisasi, pilih versi dari Gitea (CI).
- Rollback dilakukan dengan `git revert` commit deploy di `deployment/gitops/`, lalu sinkronisasi.

## Evidence

Setiap bukti disimpan di `evidence/<milestone>/` dengan `XX_evidence.jpg` dan `EVIDENCE.md`
(9 field: scope, owner, source/version, timestamp, method, observation, interpretation, limitation,
decision supported). Output teks mentah boleh disimpan di `evidence/<milestone>/raw/`.
