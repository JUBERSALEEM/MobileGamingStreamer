package android.content.pm
class PackageManager { fun getPackageInfo(name: String, flags: Int) = PackageInfo() }
class PackageInfo { val lastUpdateTime: Long = 0 }
