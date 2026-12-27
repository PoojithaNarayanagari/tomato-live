$ErrorActionPreference = "Stop"
$base = "http://localhost:8089"
$secret = "whsec_aiopen_r2_test"
# a fresh spot on each run, so riders from earlier runs don't get the offer
$lat = 12 + (Get-Random -Maximum 8000) / 1000
$lng = 77.5

function Post($path, $body, $token, $extra = @{}) {
    $headers = @{} + $extra
    if ($token) { $headers["Authorization"] = "Bearer $token" }
    if ($body -isnot [string]) { $body = $body | ConvertTo-Json -Depth 5 }
    Invoke-RestMethod -Method Post -Uri "$base$path" -Headers $headers -ContentType "application/json" -Body $body
}

function Sign($body) {
    $t = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
    $hmac = [System.Security.Cryptography.HMACSHA256]::new([Text.Encoding]::UTF8.GetBytes($secret))
    $hex = [BitConverter]::ToString($hmac.ComputeHash([Text.Encoding]::UTF8.GetBytes("$t.$body"))).Replace("-", "").ToLower()
    "t=$t,v1=$hex"
}

Write-Host "1. Create actors"
$a = Post "/api/eval/actors" @{ riders = 1; restaurants = 1; customers = 1; near = @{ lat = $lat; lng = $lng }; rider_capacity = 2 }
$rider = $a.riders[0]; $rest = $a.restaurants[0]; $cust = $a.customers[0]

Write-Host "2. Create order twice with the same key"
$key = @{ "Idempotency-Key" = [guid]::NewGuid().ToString() }
$req = @{ restaurantId = $rest.id; total = 250; lat = $lat; lng = $lng }
$order = Post "/api/orders" $req $cust.token $key
$again = Post "/api/orders" $req $cust.token $key
if ($order.id -ne $again.id) { throw "FAIL: duplicate order created" }

Write-Host "3. Forged webhook must be rejected"
$event = @{ id = "evt-$([guid]::NewGuid())"; type = "payment.succeeded"; data = @{ order_id = $order.id; amount = 250 } } | ConvertTo-Json -Compress
$rejected = $false
try { Post "/api/payments/webhook" $event $null @{ "X-Signature" = "t=1,v1=bad" } | Out-Null } catch { $rejected = $true }
if (-not $rejected) { throw "FAIL: forged webhook accepted" }

Write-Host "4. Real payment"
Post "/api/payments/webhook" $event $null @{ "X-Signature" = (Sign $event) } | Out-Null

Write-Host "5. Restaurant: ACCEPTED, then READY"
Post "/api/orders/$($order.id)/status" @{ status = "ACCEPTED" } $rest.token | Out-Null
Post "/api/riders/$($rider.id)/location" @{ lat = $lat; lng = $lng } $rider.token | Out-Null
Post "/api/orders/$($order.id)/status" @{ status = "READY" } $rest.token | Out-Null
Start-Sleep -Seconds 2

Write-Host "6. Rider accepts the offer"
$res = Invoke-RestMethod "$base/api/riders/$($rider.id)/offers" -Headers @{ Authorization = "Bearer $($rider.token)" }
$offers = @($res.offers)
if ($offers.Count -eq 0) { throw "FAIL: no offer received" }
Post "/api/riders/$($rider.id)/offers/$($offers[0].offer_id)/accept" @{} $rider.token | Out-Null

Write-Host "7. PICKED_UP, then DELIVERED"
Post "/api/orders/$($order.id)/status" @{ status = "PICKED_UP" } $rider.token | Out-Null
$final = Post "/api/orders/$($order.id)/status" @{ status = "DELIVERED" } $rider.token

Write-Host "PASS: order is $($final.status)" -ForegroundColor Green
