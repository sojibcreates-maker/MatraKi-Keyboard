# Set the display scale of the primary monitor (CI screenshots only):
# DisplayConfigSetDeviceInfo with the undocumented DPI-scale packet, the
# same call Windows Settings makes. Prints min / current / max steps.
param([int]$Percent = 150)
$ErrorActionPreference = "Stop"
Add-Type -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
public static class MkDpi {
  [StructLayout(LayoutKind.Sequential)] public struct LUID { public uint Low; public int High; }
  [StructLayout(LayoutKind.Sequential)] public struct HEADER { public int type; public int size; public LUID adapterId; public uint id; }
  [StructLayout(LayoutKind.Sequential)] public struct GET { public HEADER h; public int minRel; public int curRel; public int maxRel; }
  [StructLayout(LayoutKind.Sequential)] public struct SET { public HEADER h; public int rel; }
  [StructLayout(LayoutKind.Sequential)] public struct PATH_SOURCE { public LUID adapterId; public uint id; public uint modeInfoIdx; public uint statusFlags; }
  [StructLayout(LayoutKind.Sequential)] public struct PATH_TARGET { public LUID adapterId; public uint id; public uint modeInfoIdx; public int outputTechnology; public int rotation; public int scaling; public uint rrNum; public uint rrDen; public int scanLineOrdering; public bool targetAvailable; public uint statusFlags; }
  [StructLayout(LayoutKind.Sequential)] public struct PATH { public PATH_SOURCE src; public PATH_TARGET tgt; public uint flags; }
  [StructLayout(LayoutKind.Sequential)] public struct MODE { public int infoType; public uint id; public LUID adapterId; [MarshalAs(UnmanagedType.ByValArray, SizeConst = 48)] public byte[] data; }
  [DllImport("user32.dll")] public static extern int GetDisplayConfigBufferSizes(uint flags, out uint np, out uint nm);
  [DllImport("user32.dll")] public static extern int QueryDisplayConfig(uint flags, ref uint np, [Out] PATH[] p, ref uint nm, [Out] MODE[] m, IntPtr topo);
  [DllImport("user32.dll")] public static extern int DisplayConfigGetDeviceInfo(ref GET g);
  [DllImport("user32.dll")] public static extern int DisplayConfigSetDeviceInfo(ref SET s);
  static readonly int[] Steps = {100,125,150,175,200,225,250,300,350,400,450,500};
  public static string Set(int percent) {
    uint np, nm;
    GetDisplayConfigBufferSizes(2, out np, out nm);
    var paths = new PATH[np]; var modes = new MODE[nm];
    int rc = QueryDisplayConfig(2, ref np, paths, ref nm, modes, IntPtr.Zero);
    if (rc != 0 || np == 0) return "QueryDisplayConfig failed " + rc;
    var g = new GET(); g.h.type = -3; g.h.size = Marshal.SizeOf(typeof(GET)); g.h.adapterId = paths[0].src.adapterId; g.h.id = paths[0].src.id;
    rc = DisplayConfigGetDeviceInfo(ref g);
    if (rc != 0) return "get failed " + rc;
    int recIdx = Math.Abs(g.minRel);
    int want = Array.IndexOf(Steps, percent);
    int rel = want - recIdx;
    string info = "recommended " + Steps[recIdx] + "% cur " + Steps[recIdx + g.curRel] + "% max " + Steps[Math.Min(Steps.Length - 1, recIdx + g.maxRel)] + "%";
    if (rel > g.maxRel) rel = g.maxRel;
    var s = new SET(); s.h.type = -4; s.h.size = Marshal.SizeOf(typeof(SET)); s.h.adapterId = g.h.adapterId; s.h.id = g.h.id; s.rel = rel;
    rc = DisplayConfigSetDeviceInfo(ref s);
    return info + " -> set " + Steps[recIdx + rel] + "% rc " + rc;
  }
}
"@
Write-Host ([MkDpi]::Set($Percent))
