package androidmanager.app;

import androidmanager.content.Context;
import androidmanager.net.Downloader;
import androidmanager.os.Build;
import haxe.Json;

typedef UpdateRelease = {
	var tag:String;
	var version:String;
	var name:String;
	var notes:String;
	var url:String;
	var published:String;
	var prerelease:Bool;
	var apkName:String;
	var apkUrl:String;
	var apkSize:Float;
}

typedef UpdateCheck = {
	var available:Bool;
	var current:String;
	var ?release:UpdateRelease;
	var ?error:String;
}

/**
	Updates apps shared outside the Play Store from GitHub releases: finds the newest release, picks the APK that
	fits the device's CPU, downloads it with progress and opens the system installer.

	```haxe
	Updater.check("MultiSliceCrew", "MultiSlice", result -> if (result.available) Updater.install(result.release));
	```
**/
class Updater {
	/**
		Allows releases marked as pre-release.
	**/
	public static var includePrereleases:Bool = false;

	/**
		Words an APK name must contain, checked in order, to prefer one build when a release has several.
		Filled from the device's ABIs when empty.
	**/
	public static var preferredAbis:Array<String> = [];

	/**
		Sent as the GitHub token, to avoid the hourly limit for anonymous requests. Leave empty for public repositories.
	**/
	public static var token:String = "";

	public static var checking(default, null):Bool = false;

	public static var download(default, null):Null<Download>;

	/**
		Checks the newest release of `owner/repo` against `currentVersion`, the running app's version when null.
	**/
	public static function check(owner:String, repo:String, ?currentVersion:String, callback:UpdateCheck->Void):Void {
		final current:String = currentVersion ?? currentAppVersion();
		if (checking) {
			callback({available: false, current: current, error: "Already checking"});
			return;
		}
		checking = true;
		final url:String = 'https://api.github.com/repos/$owner/$repo/releases' + (includePrereleases ? '?per_page=10' : '/latest');
		request(url, function(data:Dynamic, error:Null<String>) {
			checking = false;
			if (error != null) {
				callback({available: false, current: current, error: error});
				return;
			}
			final release:Null<UpdateRelease> = pickRelease(data);
			if (release == null) {
				callback({available: false, current: current, error: "No release with an APK"});
				return;
			}
			callback({available: compareVersions(release.version, current) > 0, current: current, release: release});
		});
	}

	/**
		Downloads the release APK to the cache and opens the installer. Asks for the install permission when needed.
	**/
	public static function install(release:UpdateRelease, ?onProgress:Float->Void, ?onDone:Bool->Void, ?onError:String->Void):Void {
		if (release == null || release.apkUrl.length == 0) {
			if (onError != null)
				onError("No APK in this release");
			return;
		}
		final folder:String = (Context.cacheDir ?? "") + "/updates";
		#if sys
		try {
			if (!sys.FileSystem.exists(folder))
				sys.FileSystem.createDirectory(folder);
		} catch (e:Dynamic) {}
		#end
		final path:String = '$folder/${safeName(release.apkName)}';
		if (download != null && !download.finished)
			Downloader.cancel(download.id);
		download = Downloader.download(release.apkUrl, path, {
			resume: true,
			onProgress: (loaded, total) -> if (onProgress != null) onProgress(total > 0 ? loaded / total : 0),
			onComplete: saved -> {
				download = null;
				#if sys
				if (release.apkSize > 0 && sys.FileSystem.exists(saved) && sys.FileSystem.stat(saved).size != Std.int(release.apkSize)) {
					if (onError != null)
						onError("The download is incomplete");
					return;
				}
				#end
				Packages.installApk(saved, ok -> if (onDone != null) onDone(ok));
			},
			onError: message -> {
				download = null;
				if (onError != null)
					onError(message);
			},
			onCancel: () -> {
				download = null;
				if (onError != null)
					onError("Cancelled");
			}
		});
		if (download == null && onError != null)
			onError("Could not start the download");
	}

	public static function cancel():Void {
		if (download != null)
			Downloader.cancel(download.id);
		download = null;
	}

	/**
		Removes downloaded update files, for after the update was installed.
	**/
	public static function clearCache():Void {
		#if sys
		final folder:String = (Context.cacheDir ?? "") + "/updates";
		try {
			if (sys.FileSystem.exists(folder))
				for (name in sys.FileSystem.readDirectory(folder))
					sys.FileSystem.deleteFile('$folder/$name');
		} catch (e:Dynamic) {}
		#end
	}

	/**
		Compares versions like `1.2.10` and `v1.2.9-beta`. Returns a positive number when `a` is newer.
		A pre-release is older than the same version without one.
	**/
	public static function compareVersions(a:String, b:String):Int {
		final left = splitVersion(a);
		final right = splitVersion(b);
		final count:Int = Std.int(Math.max(left.numbers.length, right.numbers.length));
		for (i in 0...count) {
			final x:Int = i < left.numbers.length ? left.numbers[i] : 0;
			final y:Int = i < right.numbers.length ? right.numbers[i] : 0;
			if (x != y)
				return x > y ? 1 : -1;
		}
		if (left.suffix == right.suffix)
			return 0;
		if (left.suffix.length == 0)
			return 1;
		if (right.suffix.length == 0)
			return -1;
		return left.suffix > right.suffix ? 1 : -1;
	}

	public static function currentAppVersion():String {
		final info = Application.info;
		return info != null ? info.versionName : "0";
	}

	static function splitVersion(version:String):{numbers:Array<Int>, suffix:String} {
		var text:String = StringTools.trim(version ?? "");
		if (text.length > 0 && (text.charAt(0) == "v" || text.charAt(0) == "V"))
			text = text.substr(1);
		final plus:Int = text.indexOf("+");
		if (plus >= 0)
			text = text.substr(0, plus);
		final dash:Int = text.indexOf("-");
		final suffix:String = dash >= 0 ? text.substr(dash + 1).toLowerCase() : "";
		final core:String = dash >= 0 ? text.substr(0, dash) : text;
		final numbers:Array<Int> = [];
		for (part in core.split(".")) {
			final digits:EReg = ~/^(\d+)/;
			numbers.push(digits.match(part) ? Std.parseInt(digits.matched(1)) : 0);
		}
		return {numbers: numbers, suffix: suffix};
	}

	static function pickRelease(data:Dynamic):Null<UpdateRelease> {
		final list:Array<Dynamic> = Std.isOfType(data, Array) ? data : (data != null ? [data] : []);
		for (entry in list) {
			if (entry == null || entry.draft == true)
				continue;
			if (entry.prerelease == true && !includePrereleases)
				continue;
			final assets:Array<Dynamic> = entry.assets != null ? entry.assets : [];
			final apk:Null<Dynamic> = pickApk(assets);
			if (apk == null)
				continue;
			final tag:String = entry.tag_name != null ? Std.string(entry.tag_name) : "";
			return {
				tag: tag,
				version: tag,
				name: entry.name != null ? Std.string(entry.name) : tag,
				notes: entry.body != null ? Std.string(entry.body) : "",
				url: entry.html_url != null ? Std.string(entry.html_url) : "",
				published: entry.published_at != null ? Std.string(entry.published_at) : "",
				prerelease: entry.prerelease == true,
				apkName: Std.string(apk.name),
				apkUrl: Std.string(apk.browser_download_url),
				apkSize: apk.size != null ? apk.size : 0
			};
		}
		return null;
	}

	static function pickApk(assets:Array<Dynamic>):Null<Dynamic> {
		final apks:Array<Dynamic> = [
			for (asset in assets)
				if (asset != null && asset.name != null && StringTools.endsWith(Std.string(asset.name).toLowerCase(), ".apk")) asset
		];
		if (apks.length <= 1)
			return apks.length == 1 ? apks[0] : null;
		final wanted:Array<String> = preferredAbis.length > 0 ? preferredAbis : abiWords();
		for (word in wanted)
			for (apk in apks)
				if (Std.string(apk.name).toLowerCase().indexOf(word) >= 0)
					return apk;
		for (apk in apks) {
			final name:String = Std.string(apk.name).toLowerCase();
			if (name.indexOf("universal") >= 0 || name.indexOf("all") >= 0)
				return apk;
		}
		return apks[0];
	}

	static function abiWords():Array<String> {
		final words:Array<String> = [];
		for (abi in Build.SUPPORTED_ABIS) {
			final lower:String = abi.toLowerCase();
			words.push(lower);
			switch (lower) {
				case "arm64-v8a":
					words.push("arm64");
					words.push("aarch64");
				case "armeabi-v7a":
					words.push("armv7");
					words.push("arm32");
				case "x86_64":
					words.push("x64");
				default:
			}
		}
		return words;
	}

	static function safeName(name:String):String {
		final cleaned:String = ~/[^A-Za-z0-9._-]/g.replace(name, "_");
		return cleaned.length > 0 ? cleaned : "update.apk";
	}

	static function request(url:String, done:(Dynamic, Null<String>) -> Void):Void {
		#if (sys && target.threaded)
		sys.thread.Thread.create(function() {
			var result:Dynamic = null;
			var error:Null<String> = null;
			try {
				final http:haxe.Http = new haxe.Http(url);
				http.setHeader("Accept", "application/vnd.github+json");
				http.setHeader("User-Agent", "android-manager");
				if (token.length > 0)
					http.setHeader("Authorization", 'Bearer $token');
				http.onData = text -> result = Json.parse(text);
				http.onError = message -> error = message;
				http.request(false);
			} catch (e:Dynamic) {
				error = Std.string(e);
			}
			haxe.MainLoop.runInMainThread(() -> done(result, error));
		});
		#else
		done(null, "Unsupported platform");
		#end
	}
}
