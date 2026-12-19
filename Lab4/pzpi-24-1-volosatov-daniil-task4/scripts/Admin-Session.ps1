function New-AdminSession {
    param([Parameter(Mandatory)][string]$Api)
    if ($Api -notmatch '^https://[^/]+$') {
        throw 'Use an HTTPS origin without a trailing slash.'
    }
    $credentials = Get-Credential -Message 'Dedicated demonstration backend Administrator (email and password)'
    $session = New-Object Microsoft.PowerShell.Commands.WebRequestSession
    $csrf = Invoke-RestMethod "$Api/api/v1/auth/csrf" -WebSession $session
    $headers = @{}
    $headers[$csrf.headerName] = $csrf.token
    $password = $credentials.GetNetworkCredential().Password
    try {
        $body = @{
            email    = $credentials.UserName
            password = $password
        } | ConvertTo-Json -Compress
        $loginParameters = @{
            Uri = "$Api/api/v1/auth/login"
            Method = 'Post'
            WebSession = $session
            Headers = $headers
            ContentType = 'application/json'
            Body = [Text.Encoding]::UTF8.GetBytes($body)
        }
        $me = Invoke-RestMethod @loginParameters
        if ($me.role -ne 'ADMINISTRATOR') {
            throw 'Administrator role required.'
        }
    }
    catch {
        throw 'Administrator login failed; check trusted TLS, credentials and backend configuration.'
    }
    finally {
        $password = $null
        $body = $null
        $loginParameters = $null
        $credentials = $null
    }
    $csrf = Invoke-RestMethod "$Api/api/v1/auth/csrf" -WebSession $session
    $headers = @{}
    $headers[$csrf.headerName] = $csrf.token
    return @{
        Api     = $Api
        Session = $session
        Headers = $headers
    }
}

function Invoke-AdminApi {
    param($Context, [string]$Method, [string]$Path, $Body)
    $parameters = @{
        Uri        = ($Context.Api + '/api/v1' + $Path)
        Method     = $Method
        WebSession = $Context.Session
        Headers    = $Context.Headers
    }
    if ($null -ne $Body) {
        $parameters.ContentType = 'application/json'
        $parameters.Body = [Text.Encoding]::UTF8.GetBytes(($Body | ConvertTo-Json -Depth 10 -Compress))
    }
    try {
        Invoke-RestMethod @parameters
    }
    catch {
        throw "Backend operation failed: $Method $Path. Inspect backend status without logging credentials."
    }
}

function Close-AdminSession {
    param($Context)
    Invoke-AdminApi $Context Post '/auth/logout' $null | Out-Null
}
