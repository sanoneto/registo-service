param(
    [switch]$Conversation35,
    [Parameter(Mandatory)][long]$VerifiedAt,
    [Parameter(Mandatory)][ValidatePattern('^[0-9a-f]{64}$')][string]$Fingerprint,
    [Parameter(Mandatory)][ValidateSet('UNLINKED')][string]$Billing
)
$ErrorActionPreference='Stop'
$pilot01Closed=$true
if($pilot01Closed){throw 'Pilot closed: all ten attempts consumed. No credential or container access.'}
if(!$Conversation35){throw 'Explicit conversation mode required'}
Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
public static class CoachVault {
    const string Name="ProAct.Coach.DEV.FreeOnly";
    [StructLayout(LayoutKind.Sequential,CharSet=CharSet.Unicode)]
    struct Credential {
        public uint Flags,Type;
        public string Target,Comment;
        public long Modified;
        public uint Size;
        public IntPtr Data;
        public uint Persist,Count;
        public IntPtr Attributes;
        public string Alias,User;
    }
    [DllImport("advapi32",CharSet=CharSet.Unicode,SetLastError=true)]
    static extern bool CredReadW(string name,uint type,uint flags,out IntPtr ptr);
    [DllImport("advapi32")] static extern void CredFree(IntPtr ptr);
    public static byte[] Read() {
        IntPtr ptr;
        if(!CredReadW(Name,1,0,out ptr)) throw new Exception("Missing Coach credential");
        try {
            var c=Marshal.PtrToStructure<Credential>(ptr);
            if(c.User!="Coach DEV Synthetic Only" || c.Size<40 || c.Size>512 || c.Size%2!=0)
                throw new Exception("Invalid credential");
            var bytes=new byte[c.Size/2];
            for(int i=0;i<bytes.Length;i++) bytes[i]=checked((byte)Marshal.ReadInt16(c.Data,i*2));
            return bytes;
        } finally {CredFree(ptr);}
    }
}
'@
Set-Location "$PSScriptRoot/../.."
$age=[DateTimeOffset]::UtcNow.ToUnixTimeSeconds()-$VerifiedAt
if($age -lt 0 -or $age -gt 180){throw 'Expired billing check'}
$mutex=[Threading.Mutex]::new($false,'Local\ProActCoachFreeOnly01')
if(!$mutex.WaitOne(0)){throw 'Pilot already in use'}
$key=$null
try {
    $key=[CoachVault]::Read()
    if([Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($key)) -ne $Fingerprint){
        throw 'Credential mismatch'
    }
    $cp='target/free;target/classes;'+(Get-Content target/free-classpath.txt -Raw).Trim()
    $db='proact-coach-free-only-01'
    $original=docker inspect $db | ConvertFrom-Json
    if($LASTEXITCODE -or !$original -or $original.State.Status -ne 'exited' -or
        $original.Config.Image -ne 'postgres:17-alpine' -or $original.Mounts.Count -ne 1 -or
        $original.Mounts[0].Name -ne 'proact_coach_free_only_01' -or
        $original.Mounts[0].Destination -ne '/var/lib/postgresql/data'){
        throw 'Original stopped ledger required'
    }
    $id=$original.Id
    $password=($original.Config.Env | Where-Object { $_.StartsWith('POSTGRES_PASSWORD=') }).Substring(18)
    if(!$password){throw 'Database unavailable'}
    docker start $id | Out-Null
    if($LASTEXITCODE){throw 'Cannot open existing ledger'}
    try {
        $ready=$false
        for($i=0;$i -lt 20;$i++){
            Start-Sleep -Seconds 1
            docker exec $id pg_isready -h 127.0.0.1 -U coach -d coach_free | Out-Null
            if(!$LASTEXITCODE){$ready=$true;break}
        }
        if(!$ready){throw 'PostgreSQL unavailable'}
        $binding=docker port $id 5432
        if($binding -notmatch '^127[.]0[.]0[.]1:([0-9]{4,5})$'){throw 'Loopback required'}
        $port=$Matches[1]
        $info=[Diagnostics.ProcessStartInfo]::new('C:\Program Files\Java\jdk-21\bin\java.exe')
        $info.UseShellExecute=$false
        $info.WorkingDirectory=(Get-Location).Path
        $info.RedirectStandardInput=$true
        $info.Environment.Clear()
        $info.Environment['SystemRoot']=$env:SystemRoot
        $info.Environment['COACH_FREE_DB_PASSWORD']=$password
        foreach($arg in @('-Djdk.httpclient.disableRetryConnect=true','-cp',$cp,'com.aneto.registo_horas_service.security.CoachFreeOnly','FREE_ONLY',$Billing,$VerifiedAt,$Fingerprint,$port,'CONVERSATION_35')){
            $info.ArgumentList.Add([string]$arg)
        }
        $proc=[Diagnostics.Process]::Start($info)
        $proc.StandardInput.BaseStream.Write($key,0,$key.Length)
        $proc.StandardInput.Close()
        if(!$proc.WaitForExit(90000)){$proc.Kill();throw 'Pilot timeout'}
        if($proc.ExitCode){throw 'Pilot blocked. Do not retry.'}
    } finally {docker stop $id | Out-Null}
} finally {
    if($key){[array]::Clear($key,0,$key.Length)}
    $mutex.ReleaseMutex()
    $mutex.Dispose()
}
