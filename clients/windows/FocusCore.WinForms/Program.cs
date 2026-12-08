using System;
using System.IO;
using System.Windows.Forms;

namespace FocusCore.WinForms;

internal static class Program
{
    [STAThread]
    private static void Main()
    {
        Application.SetHighDpiMode(HighDpiMode.PerMonitorV2);
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);
        Application.SetColorMode(SystemColorMode.System);

        string dbPath = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "FocusCore",
            "focuscore.db");
        try { Directory.CreateDirectory(Path.GetDirectoryName(dbPath)!); } catch { }

        if (!CoreService.Instance.Open(dbPath))
            CoreService.Instance.Open("focuscore.db");

        SystemIntegration.EnsureStartMenuShortcut();
        Application.Run(new MainForm());
    }
}
