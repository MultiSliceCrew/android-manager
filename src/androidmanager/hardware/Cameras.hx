package androidmanager.hardware;

#if android
import androidmanager.jni.JNICache;
#end

typedef CameraInfo = {
	var id:String;
	var facing:String;
	var flash:Bool;
	var orientation:Int;
	var focalLength:Float;
	var hardwareLevel:Int;
	var maxWidth:Int;
	var maxHeight:Int;
	var torchLevels:Int;
}

class Cameras {
	private static inline final CLASS:String = "androidmanager/Cameras";

	public static var count(get, never):Int;

	public static function list():Array<CameraInfo> {
		final raw:Null<String> = invoke("listCameras", "()Ljava/lang/String;", [], "[]");
		try {
			final result:Null<Array<CameraInfo>> = haxe.Json.parse(raw ?? "[]");
			return result ?? [];
		} catch (e:Dynamic) {
			return [];
		}
	}

	public static function back():Null<CameraInfo>
		return byFacing("back");

	public static function front():Null<CameraInfo>
		return byFacing("front");

	public static function megapixels(camera:CameraInfo):Float
		return Math.round(camera.maxWidth * camera.maxHeight / 100000) / 10;

	public static function setTorchStrength(id:String, level:Int):Bool
		return invoke("setTorchStrength", "(Ljava/lang/String;I)Z", [id, level], false);

	private static function byFacing(facing:String):Null<CameraInfo> {
		for (camera in list())
			if (camera.facing == facing)
				return camera;
		return null;
	}

	private static function get_count():Int
		return invoke("getCount", "()I", [], 0);

	private static function invoke(method:String, signature:String, args:Array<Dynamic>, ?fallback:Dynamic):Dynamic {
		#if android
		return JNICache.call(CLASS, method, signature, args, fallback);
		#else
		return fallback;
		#end
	}
}
