package com.omnivault.explorer.shizuku;

interface IShizukuFileService {
    /** Returns pipe-separated lines: isDir|size|lastModified|isHidden|canRead|canWrite|name|path */
    List<String> listDirectory(String path, boolean showHidden) = 1;
    boolean exists(String path) = 2;
    boolean isDirectory(String path) = 3;
    boolean mkdirs(String path) = 4;
    boolean createNewFile(String path) = 5;
    boolean deleteRecursively(String path) = 6;
    boolean rename(String oldPath, String newPath) = 7;
    boolean copyPath(String srcPath, String dstPath) = 8;
    /** Read up to maxBytes starting at offset (for preview/copy out to shared storage). */
    byte[] readBytes(String path, long offset, int length) = 9;
    /** Returns file length in bytes or -1 if missing/not a regular file. */
    long getFileSize(String path) = 10;
    boolean writeBytes(String path, in byte[] data, boolean append) = 11;
    String getUidInfo() = 12;
    /** Deletes file or folder with shell rm -rf fallback; returns "OK" or error description. */
    String deleteWithDetail(String path) = 13;
    /** Returns "totalBytes|fileCount|dirCount|perms" for a folder or file. */
    String getPathStats(String path) = 14;
    /** Recursively searches inside a Shizuku-accessible path. */
    List<String> searchRecursive(String rootPath, String query, boolean showHidden, int maxResults) = 15;
    /** Runs a shell command inside Shizuku uid (e.g. pm uninstall --user 0, pm disable-user). Returns "exitCode|output". */
    String execCommand(String command) = 16;
    void destroy() = 16777114;
}
