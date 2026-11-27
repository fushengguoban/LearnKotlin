package com.example.testdome.other;

import android.app.Service;
import android.content.ComponentName;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Timer;
import java.util.TimerTask;

public class BootService extends Service {

	private String TAG = "BootService";
	private String outPackageInfo;
	private String PACKAGE_NAME = "com.example.testdome";   //�����ǰ���
	private String PACKAGE_ACTIVITY = "com.example.testdome.other.MainOtherActivity";//����������

	@Override
	public IBinder onBind(Intent intent) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void onCreate() {
		// TODO Auto-generated method stub
		super.onCreate();
		Log.d(TAG, "onCreate");
		ApplicationLauncher(PACKAGE_NAME,PACKAGE_ACTIVITY);
	}

	@Override
	public void onStart(Intent intent, int startId) {
		// TODO Auto-generated method stub
		super.onStart(intent, startId);


//  �����ǿ�����ʱ��ѯǰ̨apk�Ķ�ʱ����
		MyTimerTask timerTask = new MyTimerTask();
		Timer timer = new Timer(true);
		timer.schedule(timerTask, 0, 60000);//
	}

	public class MyTimerTask extends TimerTask {
		@Override
		public void run() {

			String packageInfo = RootCommand("dumpsys window | grep mCurrentFocus");//��ȡǰ̨Ӧ��
		//	Log.d(TAG, "packageInfo = "+packageInfo);
			if(!(packageInfo.contains(PACKAGE_NAME))){
			//	Log.d(TAG, "PACKAGE_NAME============11111 ");
				ApplicationLauncher(PACKAGE_NAME,PACKAGE_ACTIVITY);
			}
		}
	}
	
	private boolean ApplicationLauncher(String PackageName, String ActivityName)                   
    {                                                                                              
            ComponentName componentName = new ComponentName(PackageName, ActivityName);                
            Intent intent = new Intent(Intent.ACTION_MAIN);                                            
            intent.setComponent(componentName);                                                        
            if (getApplication().getPackageManager().resolveActivity(intent, 0) == null)                       
            {                                                                                          
                    return false; // no this activity                                                      
            }                                                                                          
            intent.addCategory(Intent.CATEGORY_LAUNCHER);                                              
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            getApplication().startActivity(intent);                                                            
            return true;                                                                               
    } 
	
	private String RootCommand(String cmd) 
	{
			  Process process = null;
			  DataOutputStream os = null;
			  DataInputStream is = null;
			  try 
			  {
					   process = Runtime.getRuntime().exec("su");
					   os = new DataOutputStream(process.getOutputStream());
					   os.writeBytes(cmd + "\n");
					   os.writeBytes("exit\n");
					   os.flush();
					   
					   int aa = process.waitFor();
					   is = new DataInputStream(process.getInputStream());
					   
					   byte[] buffer = new byte[is.available()];
					   is.read(buffer);
					   
					   outPackageInfo = new  String(buffer);
					   Log.d(TAG, outPackageInfo);
			  } 
			  catch (Exception e) 
			  {
			   		 e.printStackTrace();
			  } 
			  finally 
			 	{
					   try 
					   {
						    if (os != null) 
						    {
						     		os.close();
						    }
						    if (is != null) 
						    {
						     		is.close();
						    }
						    process.destroy();
					   } 
					   catch (Exception e) {
					   }
			  }
			return outPackageInfo;
	}

}
