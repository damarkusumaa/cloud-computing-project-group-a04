## Ringkasan
<!-- Apa yang berubah dan kenapa -->

## Area
- [ ] Application & Data (`source/`)
- [ ] Platform / GitOps (`deployment/gitops/`)
- [ ] Automation / infra (`automation/`)
- [ ] Evidence / dokumen / ADR

## Checklist
- [ ] Tidak ada password, token, atau Secret asli yang ikut ter-commit
- [ ] Test lokal lulus (`./mvnw verify`) bila mengubah `source/`
- [ ] `kubectl kustomize deployment/gitops/overlays/dev` valid bila mengubah manifest
- [ ] Tidak mengubah `newTag` secara manual
- [ ] ADR / evidence diperbarui bila ada keputusan baru

## Bukti / cara uji
<!-- Perintah, screenshot, atau link ke evidence/ -->
