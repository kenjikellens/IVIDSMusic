using System;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Text;
using System.Threading;
using System.Windows.Forms;

namespace IvidsMusic.Launcher
{
    internal static class Program
    {
        private const string ResourceName = "app.zip";
        private const string InnerExecutableName = "IVIDS Music.exe";

        /// <summary>
        /// Unpacks the embedded desktop application runtime once per build hash into LocalAppData
        /// and launches the native Compose Desktop executable immediately without showing a console.
        /// </summary>
        [STAThread]
        private static int Main(string[] args)
        {
            try
            {
                string buildId = ResolveBuildId();
                string cacheRoot = Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                    "IVIDSMusic",
                    "v"
                );
                string appDir = Path.Combine(cacheRoot, buildId);
                string exePath = Path.Combine(appDir, InnerExecutableName);

                if (!File.Exists(exePath))
                {
                    UnpackRuntime(cacheRoot, appDir, exePath, buildId);
                }

                ProcessStartInfo psi = new ProcessStartInfo();
                psi.FileName = exePath;
                psi.WorkingDirectory = appDir;
                psi.UseShellExecute = true;
                if (args != null && args.Length > 0)
                {
                    psi.Arguments = BuildArguments(args);
                }
                Process.Start(psi);
                return 0;
            }
            catch (Exception ex)
            {
                MessageBox.Show(
                    "Unable to start IVIDS Music.\n\n" + ex.Message,
                    "IVIDS Music",
                    MessageBoxButtons.OK,
                    MessageBoxIcon.Error
                );
                return 1;
            }
        }

        /// <summary>
        /// Extracts the embedded desktop runtime archive into a staging directory and promotes it atomically.
        /// </summary>
        private static void UnpackRuntime(string cacheRoot, string appDir, string exePath, string buildId)
        {
            using (Mutex mutex = new Mutex(false, "Local\\IVIDSMusic_Unpack_" + buildId))
            {
                bool acquired = false;
                try
                {
                    try
                    {
                        acquired = mutex.WaitOne(TimeSpan.FromSeconds(120), false);
                    }
                    catch (AbandonedMutexException)
                    {
                        acquired = true;
                    }

                    if (File.Exists(exePath))
                    {
                        return;
                    }

                    Directory.CreateDirectory(cacheRoot);
                    CleanupOldBuilds(cacheRoot, buildId);

                    string stagingDir = appDir + "_tmp_" + Process.GetCurrentProcess().Id;
                    if (Directory.Exists(stagingDir))
                    {
                        Directory.Delete(stagingDir, true);
                    }
                    Directory.CreateDirectory(stagingDir);

                    Assembly self = Assembly.GetExecutingAssembly();
                    using (Stream stream = self.GetManifestResourceStream(ResourceName))
                    {
                        if (stream == null)
                        {
                            throw new InvalidOperationException("Embedded runtime payload is missing.");
                        }
                        ExtractArchive(stream, stagingDir);
                    }

                    if (Directory.Exists(appDir))
                    {
                        Directory.Delete(appDir, true);
                    }
                    Directory.Move(stagingDir, appDir);
                }
                finally
                {
                    if (acquired)
                    {
                        mutex.ReleaseMutex();
                    }
                }
            }
        }

        /// <summary>
        /// Streams every archive entry to [targetRoot] while blocking path traversal outside the app directory.
        /// </summary>
        private static void ExtractArchive(Stream archiveStream, string targetRoot)
        {
            string fullRoot = Path.GetFullPath(targetRoot);
            if (!fullRoot.EndsWith(Path.DirectorySeparatorChar.ToString()))
            {
                fullRoot += Path.DirectorySeparatorChar;
            }

            using (ZipArchive archive = new ZipArchive(archiveStream, ZipArchiveMode.Read))
            {
                foreach (ZipArchiveEntry entry in archive.Entries)
                {
                    string relPath = entry.FullName.Replace('/', Path.DirectorySeparatorChar);
                    string destination = Path.GetFullPath(Path.Combine(fullRoot, relPath));
                    if (!destination.StartsWith(fullRoot, StringComparison.OrdinalIgnoreCase))
                    {
                        throw new InvalidOperationException("Invalid archive entry path: " + entry.FullName);
                    }

                    if (string.IsNullOrEmpty(entry.Name))
                    {
                        Directory.CreateDirectory(destination);
                        continue;
                    }

                    string parent = Path.GetDirectoryName(destination);
                    if (!string.IsNullOrEmpty(parent))
                    {
                        Directory.CreateDirectory(parent);
                    }

                    using (Stream inStream = entry.Open())
                    using (FileStream outStream = File.Create(destination))
                    {
                        inStream.CopyTo(outStream);
                    }
                }
            }
        }

        /// <summary>
        /// Deletes stale extracted versions in [cacheRoot] so repeated upgrades do not accumulate disk usage.
        /// </summary>
        private static void CleanupOldBuilds(string cacheRoot, string activeBuildId)
        {
            foreach (string dir in Directory.GetDirectories(cacheRoot))
            {
                string name = Path.GetFileName(dir);
                if (string.Equals(name, activeBuildId, StringComparison.OrdinalIgnoreCase))
                {
                    continue;
                }
                try
                {
                    Directory.Delete(dir, true);
                }
                catch
                {
                }
            }
        }

        /// <summary>
        /// Reads the embedded build fingerprint from [AssemblyInformationalVersionAttribute].
        /// </summary>
        private static string ResolveBuildId()
        {
            Assembly self = Assembly.GetExecutingAssembly();
            AssemblyInformationalVersionAttribute attr = (AssemblyInformationalVersionAttribute)Attribute.GetCustomAttribute(
                self,
                typeof(AssemblyInformationalVersionAttribute)
            );
            string raw = attr != null ? attr.InformationalVersion : null;
            if (string.IsNullOrWhiteSpace(raw))
            {
                return "default";
            }
            return raw.Trim();
        }

        /// <summary>
        /// Quotes command-line arguments safely when forwarding them to the unpacked desktop binary.
        /// </summary>
        private static string BuildArguments(string[] args)
        {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < args.Length; i++)
            {
                if (i > 0) sb.Append(' ');
                string arg = args[i] ?? string.Empty;
                if (arg.Length == 0 || arg.IndexOfAny(new char[] { ' ', '\t', '"' }) >= 0)
                {
                    sb.Append('"');
                    sb.Append(arg.Replace("\"", "\\\""));
                    sb.Append('"');
                }
                else
                {
                    sb.Append(arg);
                }
            }
            return sb.ToString();
        }
    }
}
