# Verification only. Never return the key, its fingerprint or a request.
param([Parameter(Mandatory)][ValidatePattern('^[0-9a-fA-F]{64}$')][string]$Fingerprint)
$ErrorActionPreference='Stop'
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
$key=$null
try {
    $key=[CoachVault]::Read()
    if([Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($key)) -ne $Fingerprint){
        throw 'Credential mismatch'
    }
    'Verified'
} finally {
    if($null -ne $key){[Array]::Clear($key,0,$key.Length)}
}
