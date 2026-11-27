package com.example.testdome.other;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import com.example.testdome.R;

public class MainOtherActivity extends Activity {
	

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.activity_main);
//		xhApiManager = new XHApiManager();
		Intent intent = new Intent(MainOtherActivity.this,BootService.class);
		startService(intent);
	}	
}
