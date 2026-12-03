(Invoke-RestMethod "http://127.0.0.1:9090/api/v1/targets").data.activeTargets | Select-Object scrapePool, scrapeUrl, health | Format-Table -AutoSize
