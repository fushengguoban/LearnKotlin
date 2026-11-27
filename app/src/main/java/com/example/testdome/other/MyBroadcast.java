package com.example.testdome.other;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public class MyBroadcast extends BroadcastReceiver {

	static final String BOOT_COMPLETED = "android.intent.action.BOOT_COMPLETED";

	@Override
	public void onReceive(Context context, Intent intent) {
		// TODO Auto-generated method stub

		String action = intent.getAction();

		if (action.equals(BOOT_COMPLETED)) {

//			Intent intent1 = new Intent(context, MainActivity.class);
//			intent1.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
//			context.startActivity(intent1);
			
			Intent startService = new Intent(context, BootService.class);
			Log.d("eric", "-------------------!!!!");
			context.startService(startService);
		}
	}

}
