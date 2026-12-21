/*
  Copyright (c) 2024-2026, OCR Studio
  All rights reserved.
*/

package ai.ocrstudio.sdk.sample;



import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.util.Log;

import androidx.lifecycle.MutableLiveData;

import ai.ocrstudio.sdk.OCRStudioSDKImage;
import ai.ocrstudio.sdk.OCRStudioSDKInstance;
import ai.ocrstudio.sdk.OCRStudioSDKPixelFormat;
import ai.ocrstudio.sdk.OCRStudioSDKProcessingConfig;
import ai.ocrstudio.sdk.OCRStudioSDKResult;
import ai.ocrstudio.sdk.OCRStudioSDKSession;
import ai.ocrstudio.sdk.OCRStudioSDKTarget;



import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * THE ENGINE WRAPPER SINGLETON
 * Implements engine loading
 * exposes the engine loading state as a LiveData
 */
public class Engine {
    private static final String TAG = "myapp.Engine";
    private static OCRStudioSDKInstance instance;
    private static final Character separator = ':';
    private static final List<String> documents = new ArrayList<>();
    private static final List<String> sessionTypes = new ArrayList<>();
    private static final List<String> textModes = new ArrayList<>();

    private static OCRStudioSDKProcessingConfig sdkConfig;
    // Guards against double loading: recreated activities call load() twice before
    // the Loading state becomes visible (postValue is async), so check-and-set is atomic.
    private static final AtomicBoolean isLoadStarted = new AtomicBoolean(false);

    public enum LoadingState{
        Empty, Loading, Ready, Error
    }
    public static Boolean isTwoSidedAvailable = false;
    public static Boolean isTwoSidedEnabled = false;

    public static MutableLiveData<LoadingState> loadingState = new MutableLiveData<>(LoadingState.Empty);
    public static String error = null;

    public static OCRStudioSDKInstance getInstance() {return instance;}
    public static List<String> getTextModes() {return textModes;}
    public static void setSDKConfig(OCRStudioSDKProcessingConfig config) {sdkConfig = config;}
    public static OCRStudioSDKProcessingConfig getSDKConfig() {return sdkConfig;}


    /**
     * Load all required data from files
     * and create the OCRStudioSDKInstance object as result
     * @param context - the application context for file reading operations
     */
    public static void load(Context context) {
        if (!isLoadStarted.compareAndSet(false, true)) {
            return;
        }

        loadingState.postValue(LoadingState.Loading);
        Context applicationContext = context.getApplicationContext();
        new Thread(() -> {
            try {
                // load library
                System.loadLibrary("jniocrstudiosdk");

                // Read config file into memory
                byte[] configData = loadConfigFile(applicationContext);

                // Create Engine instance
                JSONObject params = new JSONObject();
                params.put("enable_lazy_initialization",    true);
                params.put("enable_delayed_initialization", false);
                instance = OCRStudioSDKInstance.CreateFromBuffer(configData, params.toString());
                Log.w("sessionParams", params.toString());

                loadingState.postValue(LoadingState.Ready);
            } catch (Throwable e) {
                isLoadStarted.set(false);
                Log.e(TAG,"Load engine",e);
                error = e.getMessage() != null ? e.getMessage() : e.toString();
                loadingState.postValue(LoadingState.Error);
            }
        }).start();
    }

    /**
     * Read the config file from assets/config into a byte array.
     * available() is exact for asset streams and a single read() fills the array,
     * so it is allocated once with no copies — unlike a growing ByteArrayOutputStream (OOM on large configs).
     */
    private static byte[] loadConfigFile(Context context) throws IOException {
        AssetManager assetManager = context.getAssets();
        String configFilename = null;
        String[] fileList = assetManager.list("config");
        if (fileList != null) {
            for (String file : fileList) {
                if (file.endsWith(".ocr")) {
                    configFilename = file;
                    break;
                }
            }
        }
        if (configFilename == null) {
            throw new IOException("configuration file is not found");
        }
        try (InputStream inputStream = assetManager.open("config/" + configFilename)) {
            byte[] data = new byte[inputStream.available()];
            inputStream.read(data);
            return data;
        }
    }

    public static String[] getDocumentsList() {

        if (documents.isEmpty() && textModes.isEmpty()) {
            OCRStudioSDKInstance engine = instance;

            try {
                JSONObject engineJson;
                engineJson = new JSONObject(engine.Description());
                JSONArray targetGroupsArray = engineJson.getJSONArray("target_groups");
                Log.w("targetGroupsArray", targetGroupsArray.toString());
                if (sessionTypes.contains("text_recognition")) {
                    //Parsing text modes
                    for (int tg_index = 0; tg_index < targetGroupsArray.length(); tg_index++) {
                        JSONObject targetGroup = targetGroupsArray.getJSONObject(tg_index);
                        String mode = targetGroup.getString("target_group_type");
                        JSONArray textTargetsArray = targetGroup.getJSONArray("targets");
                        for (int textTarget_index = 0; textTarget_index < textTargetsArray.length(); textTarget_index++) {
                            String mask = textTargetsArray.getString(textTarget_index);
                            textModes.add(mode + separator + mask);
                        }
                    }
                }
                else {
                    //Parsing other modes
                    for (int tg_index = 0; tg_index < targetGroupsArray.length(); tg_index++) {
                        JSONObject targetGroup = targetGroupsArray.getJSONObject(tg_index);
                        String mode = targetGroup.getString("target_group_type");
                        Log.w("target_group_type", mode);
                        JSONArray masksArray = targetGroup.getJSONArray("target_masks");
                        for (int mask_index = 0; mask_index < masksArray.length(); mask_index++) {
                            String mask = masksArray.getString(mask_index);
                            documents.add(mode + separator + mask);
                        }
                    }
                }
            } catch (JSONException e) {
                throw new RuntimeException(e);
            }
        }

        //Returning correct list
        List<String> list = sessionTypes.contains("text_recognition") ? textModes : documents;
        return list.toArray(new String[0]);
    }

    public static List<String> getSessionTypes() {
        if (sessionTypes.isEmpty()) {
            OCRStudioSDKInstance engine = instance;
            JSONObject engineJson;
            try {
                engineJson = new JSONObject(engine.Description());
                Log.w(TAG, engineJson.toString());
                JSONArray sessionTypesArray = engineJson.getJSONArray("session_types");
                for (int st_index = 0; st_index < sessionTypesArray.length(); st_index++) {
                    String sessionType = sessionTypesArray.getString(st_index);
                    sessionTypes.add(sessionType);
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
        return sessionTypes;
    }

    public static String getFaceMatching(Object imageAObject, Object imageBObject) throws JSONException {
        Log.d(TAG,"getFaceMatching "+imageAObject+" "+imageBObject);
        JSONObject sessionParamsJson = new JSONObject();
        // 2.1 Set session_type
        // session_type: "face_matching" for face comparative
        sessionParamsJson.put("session_type", "face_matching");
        // 2.2 Set target_group_type
        sessionParamsJson.put("target_group_type", "default");
        String sessionParams = sessionParamsJson.toString();
        try {
            OCRStudioSDKInstance engine = instance;
            OCRStudioSDKSession session = engine.CreateSession(SettingsStore.signature, sessionParams);
            
            OCRStudioSDKImage imageA = getImage(imageAObject);
            OCRStudioSDKImage imageB = getImage(imageBObject);


            // PROCESS images
            session.ProcessImage(imageA);
            session.ProcessImage(imageB);

            // Read the result
            OCRStudioSDKResult result = session.CurrentResult();
            OCRStudioSDKTarget target = result.TargetByIndex(0);

            if (target.HasItem("string", "similarity_estimation")) {
                return "Similarity: " + target.Item("string", "similarity_estimation").Value();
            }
            // No similarity => error => return status (which describes the error)
            return "Face compare error: " + (target.HasItem("string", "face_similarity_status")
                    ? target.Item("string", "face_similarity_status").Value() : null);

        } catch (Exception e) {
            return "Face compare error: "+e.getMessage();
        }
    }

    /**
     * Create OCRStudioSDKImage object from Base64 buffer or from Bitmap
     */
    private static OCRStudioSDKImage getImage(Object imageObject) {
        if (imageObject.getClass() == String.class) {
            return OCRStudioSDKImage.CreateFromBase64FileBuffer((String) imageObject);
        } else if (imageObject.getClass() == Bitmap.class) {

            int width = ((Bitmap) imageObject).getWidth();
            int height = ((Bitmap) imageObject).getHeight();

            int bytesPerPixel = 4; // Assuming ARGB_8888 format, where each pixel occupies 4 bytes (8 bits per channel)

            int bytesPerLine = width * bytesPerPixel;
            int bytesPerChannel = bytesPerPixel / 4; // Each channel (A, R, G, B) has 8 bits

            int bufferSize = bytesPerLine * height;
            byte[] byteArray = new byte[bufferSize];

            ByteBuffer byteBuffer = ByteBuffer.wrap(byteArray);
            ((Bitmap) imageObject).copyPixelsToBuffer(byteBuffer);

            return OCRStudioSDKImage.CreateFromPixelBuffer(byteArray,
                    width,
                    height,
                    bytesPerLine,
                    bytesPerChannel,
                    OCRStudioSDKPixelFormat.OCRSTUDIOSDK_PIXEL_FORMAT_RGBA);
        } else {
            return null;
        }
    }
}

