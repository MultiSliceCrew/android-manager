package androidmanager.hardware;

#if android
import androidmanager.jni.JNICache;
#end

class Nfc {
	private static inline final CLASS:String = "androidmanager/NfcState";

	public static var available(get, never):Bool;
	public static var enabled(get, never):Bool;

	public static function openSettings():Bool
		return invoke("openSettings", "()Z", false);

	private static function get_available():Bool
		return invoke("isAvailable", "()Z", false);

	private static function get_enabled():Bool
		return invoke("isEnabled", "()Z", false);

	private static function invoke(method:String, signature:String, fallback:Bool):Bool {
		#if android
		return JNICache.call(CLASS, method, signature, [], fallback);
		#else
		return fallback;
		#end
	}
}
