package androidmanager.net;

import androidmanager.tools.Poller;
#if android
import androidmanager.jni.JNICache;
#end
import haxe.Json;
import lime.app.Event;

enum abstract HotspotState(String) from String to String {
	var OFF = "off";
	var STARTING = "starting";
	var ON = "on";
	var ERROR = "error";
}

/**
	Creates a Wi-Fi network for other devices to join and play together where there is no router. The network has
	no internet, Android picks its name and password, and it ends when the app closes. Android 8 and newer.

	Needs `ANDROID_MANAGER_HOTSPOT` in the project and the permission in `permission`, which is the one for
	nearby Wi-Fi devices on Android 13 and newer and the location on older versions.
**/
class LocalHotspot {
	static inline final CLASS:String = "androidmanager/LocalHotspot";

	public static var onChange(default, null):Event<HotspotState->Void> = new Event<HotspotState->Void>();

	public static var state(default, null):HotspotState = OFF;

	/**
		The name of the network, once it is on.
	**/
	public static var name(default, null):String = "";

	public static var password(default, null):String = "";

	/**
		Why it could not start.
	**/
	public static var error(default, null):String = "";

	public static var supported(get, never):Bool;

	/**
		The permission to ask for before `start`.
	**/
	public static var permission(get, never):String;

	static var polling:Bool = false;

	public static function start():Bool {
		final started:Bool = invoke("start", "()Z", [], false);
		refresh();
		if (started && !polling) {
			polling = true;
			Poller.add(function():Bool {
				refresh();
				if (state == ON || state == STARTING)
					return false;
				polling = false;
				return true;
			});
		}
		return started;
	}

	public static function stop():Void {
		invoke("stop", "()V", []);
		refresh();
	}

	/**
		The text for a QR code that joins the network when a camera reads it.
	**/
	public static function qrText():String {
		if (state != ON)
			return "";
		return 'WIFI:T:${password.length > 0 ? "WPA" : "nopass"};S:${escape(name)};P:${escape(password)};;';
	}

	public static function refresh():Void {
		final raw:Null<String> = invoke("getStatus", "()Ljava/lang/String;", [], "");
		if (raw == null || raw.length == 0)
			return;
		var status:Dynamic = null;
		try {
			status = Json.parse(raw);
		} catch (e:Dynamic) {
			return;
		}
		name = status.name ?? "";
		password = status.password ?? "";
		error = status.error ?? "";
		final next:HotspotState = status.state ?? OFF;
		if (next == state)
			return;
		state = next;
		onChange.dispatch(state);
	}

	static function escape(text:String):String
		return ~/([\\;,:"])/g.replace(text, "\\$1");

	static function get_supported():Bool
		return invoke("isSupported", "()Z", [], false);

	static function get_permission():String
		return invoke("permission", "()Ljava/lang/String;", [], "");

	static function invoke(method:String, signature:String, args:Array<Dynamic>, ?fallback:Dynamic):Dynamic {
		#if android
		return JNICache.call(CLASS, method, signature, args, fallback);
		#else
		return fallback;
		#end
	}
}
