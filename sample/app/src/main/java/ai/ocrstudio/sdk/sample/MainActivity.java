/*
  Copyright (c) 2024-2026, OCR Studio
  All rights reserved.
*/

package ai.ocrstudio.sdk.sample;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;

import static ai.ocrstudio.sdk.sample.Engine.getTextModes;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import ai.ocrstudio.sdk.OCRStudioSDKImage;
import ai.ocrstudio.sdk.OCRStudioSDKInstance;

import ai.ocrstudio.sdk.OCRStudioSDKProcessingConfig;
import ai.ocrstudio.sdk.sample.nfc.NfcState;


import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {
    private static final String TAG = "myapp.MainActivity";

    // CONTROLS
    TextView    txtVersion;
    View        viewLoadingModal;
    TextView    txtLoadingInfo;
    TextView    resultTextField;
    View        sessionToolbar; // start session buttons (no result)
    View        resultToolbar;  // clear result button
    // Faces
    View        facesLayout;
    View        faceALayout;
    View        faceBLayout;
    ImageView   faceA;
    ImageView   faceB;
    TextView    faceALabel;
    TextView    faceBLabel;
    // List
    ListView    listView;
    ResultAdapter adapter;
    // Buttons
    View        btnTarget;
    View        btnCamera;
    View        btnTwoSided;
    View        btnLiveness;
    View        btnGallery;
    View        btnPhoto;
    // NFC controls
    View        btnNfcActivate;
    View        btnNfcClose;
    View        nfcDialog;
    TextView    txtNfcStatus;
    View        txtNfcNotSupported;

    // VIEW MODEL
    MainViewModel model;

    private final static int GALLERY_UPLOAD = 0;
    private final static int PHOTO_A_UPLOAD = 1;
    private final static int PHOTO_B_UPLOAD = 2;
    private int upload = GALLERY_UPLOAD;
    public static Bitmap FaceFile;
    public static OCRStudioSDKImage Photo;
    private Uri pendingPhotoUri;

    private final Character maskDocSeparator = ':';

    GalleryUpload exampleUpload = new GalleryUpload();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Log.d(TAG, "onCreate");
        setContentView(R.layout.activity_example);
        //controls = DataBindingUtil.setContentView(this, R.layout.activity_example);

        // Create a ViewModel the first time the system calls an activity's onCreate() method.
        // Re-created activities receive the same MyViewModel instance created by the first activity.
        model = new ViewModelProvider(this).get(MainViewModel.class);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if(model.result.resultData.getValue().isEmpty())
                    finish();
                else
                    model.clearResult(MainActivity.this);
            }
        });

        adapter = new ResultAdapter(this);

        // INIT CONTROLS
        txtVersion       = findViewById(R.id.version);
        viewLoadingModal = findViewById(R.id.loading_modal);
        txtLoadingInfo   = findViewById(R.id.loading_info);
        listView         = findViewById(R.id.list);
        resultTextField  = findViewById(R.id.result_info);
        sessionToolbar   = findViewById(R.id.sessionToolbar);
        resultToolbar    = findViewById(R.id.resultToolbar);
        // Faces
        facesLayout      = findViewById(R.id.facesLayout);
        faceALayout      = findViewById(R.id.faceALayout);
        faceBLayout      = findViewById(R.id.faceBLayout);
        faceA            = findViewById(R.id.faceA);
        faceB            = findViewById(R.id.faceB);
        faceALabel       = findViewById(R.id.faceALabel);
        faceBLabel       = findViewById(R.id.faceBLabel);
        // Buttons
        btnTarget        = findViewById(R.id.button_target);
        btnCamera        = findViewById(R.id.button_camera);
        btnTwoSided      = findViewById(R.id.button_two_sided);
        btnLiveness      = findViewById(R.id.button_liveness);
        btnGallery       = findViewById(R.id.button_gallery);
        btnPhoto         = findViewById(R.id.button_photo);

        // SET HANDLERS
        findViewById(R.id.btnClearResult).setOnClickListener(v -> model.clearResult(this));

        // NFC controls
        nfcDialog        = findViewById(R.id.nfcDialog);
        txtNfcStatus     = findViewById(R.id.txtNfcStatus);
        txtNfcNotSupported=findViewById(R.id.txt_nfc_not_supported);
        btnNfcActivate   = findViewById(R.id.btn_nfc_activate);
        btnNfcClose      = findViewById(R.id.btn_nfc_close);

        // SUBSCRIBE TO LIVE DATA
        // Engine loading state
        Engine.loadingState.observe(this,this::onEngineLoadingStateChanged);
        // Result
        model.result.resultData.observe(this, this::onResultDataChanged);
        // Faces
        model.faces.facesData.observe(this, this::onFacesDataChanged);
        // NFC state
        model.nfc.nfcState.observe(this, this::onNfcStateChanged);

        // Start engine loading
        Engine.load(this);

    }


    //----------------------------------------------------------------------------------------------
    // ENGINE LOADING
    /**
     * Engine loading state live data observer
     * @param loadingState
     */
    private void onEngineLoadingStateChanged(Engine.LoadingState loadingState){
        Log.d(TAG, "onEngineLoadingStateChanged "+loadingState);
        switch (loadingState){
            case Empty:
            case Loading:
                txtLoadingInfo.setText("Engine is loading...");
                viewLoadingModal.setVisibility(VISIBLE);
                break;
            case Error:
                txtLoadingInfo.setText(Engine.error);
                viewLoadingModal.setVisibility(VISIBLE);
                break;
            case Ready:
                viewLoadingModal.setVisibility(GONE);
                onEngineLoaded();
                break;
        }
    }
    /**
     * Updates the UI when Engine is loaded
     */
    private void onEngineLoaded(){
        txtVersion.setText("OCRStudioSDK Library Version: " + OCRStudioSDKInstance.LibraryVersion());

        // Button handlers
        btnNfcActivate.setOnClickListener(v -> model.nfc.activate(this));
        btnNfcClose.setOnClickListener(v -> model.nfc.close(this));

        // ListView
        listView.setAdapter(adapter);
        loadKYC(getApplicationContext());
        List<String> sessionTypes = Engine.getSessionTypes();
        Log.w(TAG,"Session types: "+sessionTypes.toString());


        // Start camera button
        if (sessionTypes.contains("video_recognition")) {
            btnCamera.setOnClickListener(v -> {
                SettingsStore.SetCurrentSessionType("video_recognition");
                openCamera(false);
                Engine.isTwoSidedEnabled = false;
            });
        }
        else btnCamera.setVisibility(GONE);

        // Two-sided recognition button
        if (sessionTypes.contains("video_recognition") && Engine.isTwoSidedAvailable)
             btnTwoSided .setOnClickListener(v -> {
                 SettingsStore.SetCurrentSessionType("video_recognition");
                 openCamera(false);
                 Engine.isTwoSidedEnabled = true;
             });
        else btnTwoSided .setVisibility(GONE);

        // Liveness button
        if (sessionTypes.contains("liveness_detection"))
             btnLiveness.setOnClickListener(v -> {
                 SettingsStore.SetCurrentSessionType("liveness_detection");
                 openCamera(false);
             });
        else btnLiveness.setVisibility(GONE);

        if (sessionTypes.contains("document_recognition") || sessionTypes.contains("text_recognition")) {
            // Load from gallery button
            btnGallery.setOnClickListener(v -> {
            if (isDoctypeSet()) {
                upload = GALLERY_UPLOAD;
                mUploadActivity.launch("image/*" );
            }
            });

            // Photo camera button
            btnPhoto.setOnClickListener(v -> {
                if (!isDoctypeSet()) return;
                pendingPhotoUri = createTempImageUri();
                mTakePhoto.launch(pendingPhotoUri);
            });
        } else {
            btnGallery.setVisibility(GONE);
            btnPhoto.setVisibility(GONE);
        }

        // Compare faces panel
        if (sessionTypes.contains("face_matching")) {
            SettingsStore.SetCurrentSessionType("face_matching");
            faceALayout.setOnClickListener(v -> {
                upload = PHOTO_A_UPLOAD;
                showPhotoDialog();
            });
            faceBLayout.setOnClickListener(v -> {
                upload = PHOTO_B_UPLOAD;
                showPhotoDialog();
            });
        } else {
            facesLayout.setVisibility(GONE);
        }

        // Select target button
        btnTarget.setOnClickListener(v -> openTargetSelector());
    }

    //----------------------------------------------------------------------------------------------
    // NFC
    @Override
    public void onResume() {
        super.onResume();
        Log.d(TAG, "onResume");
        model.nfc.onResumeActivity(this);//enable/disable NFC detection
    }
    /**
     *    A DISCOVERED NFC TAG CALLBACK
     *    When NFC tag is discovered the next function will be called
     *    The activity must have android:launchMode="singleTop"
      */
    @Override
    public void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        Log.e(TAG, "========== onNewIntent "+intent);
        List<ResultModel.ResultData> targets = model.result.resultData.getValue();
        if (targets == null || targets.size() != 1) return; //Only for recognized document
        model.nfc.onNewIntent(intent, targets.get(0).passportKey);
    }

    /**
     * NFC-state live data observer
     * Implements NFC STATE MACHINE
     * @param nfcState
     */
    private void onNfcStateChanged(NfcState nfcState){
        Log.d(TAG,"onNfcStateChanged "+nfcState);
        btnNfcClose.setEnabled(nfcState != NfcState.Stopping);
        switch (nfcState){
            case Disabled:
                // Dialog
                nfcDialog       .setVisibility(GONE);
                // Toolbar
                btnNfcActivate      .setVisibility(VISIBLE);
                txtNfcNotSupported  .setVisibility(GONE);
                break;
            case Waiting:
                // Dialog
                nfcDialog       .setVisibility(VISIBLE);
                txtNfcStatus    .setText("Move your device to nfc-tag");
                // Toolbar
                break;
            case Reading:
                // Dialog
                nfcDialog       .setVisibility(VISIBLE);
                txtNfcStatus    .setText("Reading NFC data...");
                // Toolbar
                break;
            case Checking:
                // Dialog
                nfcDialog       .setVisibility(VISIBLE);
                txtNfcStatus    .setText("Checking NFC data by the engine...");
                // Toolbar
                break;
            case Stopping:
                nfcDialog       .setVisibility(VISIBLE);
                txtNfcStatus    .setText("Stopping NFC reading...");
                // Toolbar
                break;
            case Error:
                // Dialog
                nfcDialog       .setVisibility(VISIBLE);
                txtNfcStatus    .setText("NFC error: "+model.nfc.nfcError);
                // Toolbar
                break;
            case Success:
                // Dialog
                nfcDialog       .setVisibility(GONE);
                // Toolbar
                btnNfcActivate  .setVisibility(GONE);// hide button on success
                // Show success info
                Toast.makeText(this, "NFC-data was successfully read", Toast.LENGTH_SHORT).show();
                break;
            case NotSupported:
                // Dialog
                nfcDialog       .setVisibility(GONE);
                // Toolbar
                btnNfcActivate      .setVisibility(GONE);
                txtNfcNotSupported  .setVisibility(VISIBLE);
                break;
        }

    }
    //----------------------------------------------------------------------------------------------
    // FACES
    /**
     * Faces live data observer
     * @param facesData
     */
    private void onFacesDataChanged(@NonNull FacesModel.FacesData facesData) {
        Log.w(TAG, "onFacesDataChanged A:" + facesData.faceA + "  B:"+facesData.faceB);
        // Update controls
        if(facesData.faceA!=null) { faceA.setImageBitmap(facesData.faceA); faceALabel.setVisibility(GONE); }
        else                      { faceA.setImageResource(0);             faceALabel.setVisibility(VISIBLE); }
        if(facesData.faceB!=null) { faceB.setImageBitmap(facesData.faceB); faceBLabel.setVisibility(GONE); }
        else                      { faceB.setImageResource(0);             faceBLabel.setVisibility(VISIBLE); }
        // Start compare process
        compareFaces(facesData);
    }

    /**
     * Start faces compare process
     * @param data
     */
    private void compareFaces(FacesModel.FacesData data) {
        if (data.faceA != null && data.faceB != null) {
            resultTextField.setText("Wait...");
            CompletableFuture.runAsync(() -> {
                String result;
                try {
                    result = Engine.getFaceMatching(data.faceA, data.faceB);
                } catch (Exception e) {
                    result = "Face compare error: " + e.getMessage();
                }
                String compareResult = result;
                runOnUiThread(() -> {
                    Log.d(TAG,"Faces compare result: "+compareResult);
                    resultTextField.setText(compareResult);
                });
            });
        }
    }

    /**
     * Open dialog to take a photo for faces comparing
     */
    void showPhotoDialog() {
        AlertDialog.Builder dialogBuilder = new AlertDialog.Builder(this);
        dialogBuilder.setTitle("Choose an option");

        // Create the buttons for the AlertDialog
        dialogBuilder.setPositiveButton("Gallery", (dialog, which) -> {
            mUploadActivity.launch("image/*");

        });

        dialogBuilder.setNegativeButton("Photo", (dialog, which) -> {
            Intent intent = new Intent(getApplicationContext(), FaceCameraActivity.class);
            mSelfieActivity.launch(intent);

        });

        // Create and show the AlertDialog
        AlertDialog dialog = dialogBuilder.create();
        dialog.show();
    }

    private static void loadKYC(Context context) {
        String json;
        try (InputStream is = context
                .getResources()
                .openRawResource(R.raw.kyc_config)) {

            byte[] buffer = new byte[1024];
            StringBuilder sb = new StringBuilder();

            int len;
            while ((len = is.read(buffer)) != -1) {
                sb.append(new String(buffer, 0, len));
            }

            json = sb.toString();

        } catch (Exception e) {
            Log.e(TAG, e.toString());
            return;
        }

        if (json.isEmpty()) {
            Log.e(TAG, "KYCJson is empty");
            Engine.isTwoSidedAvailable = false;
            return;
        }
        else {
            Engine.isTwoSidedAvailable = true;
        }

        byte[] configBuffer = json.getBytes(StandardCharsets.UTF_8);
        OCRStudioSDKProcessingConfig sdkConfig = OCRStudioSDKProcessingConfig.CreateFromBuffer(configBuffer);
        Engine.setSDKConfig(sdkConfig);
    }

    //----------------------------------------------------------------------------------------------

    // Selfie activity
    ActivityResultLauncher<Intent> mSelfieActivity = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            new ActivityResultCallback<ActivityResult>() {
                @Override
                public void onActivityResult(ActivityResult result) {
                    if (result.getResultCode() == Activity.RESULT_OK) {
                        if (upload == PHOTO_A_UPLOAD) {
                            model.faces.setFaceA(FaceFile);
                        } else { //PHOTO_B_UPLOAD only
                            model.faces.setFaceB(FaceFile);
                        }
                    }
                }
            });

    // File upload activity
    ActivityResultLauncher<String> mUploadActivity = registerForActivityResult(
            new ActivityResultContracts.GetContent(), uri -> {
                if (upload == GALLERY_UPLOAD) {
                    model.result.clear();
                }

                if (uri == null) {
                    resultTextField.setText("No image was selected");
                    return;
                }
                resultTextField.setText("Recognizing...");

                try {
                    // Get bitmap from file
                    Bitmap gallery_file;

                    if (Build.VERSION.SDK_INT >=29 ) {
                        gallery_file = ImageDecoder.decodeBitmap(ImageDecoder.createSource(this.getContentResolver(), uri), (imageDecoder, imageInfo, source1) -> imageDecoder.setMutableRequired(true));

                    } else {
                        gallery_file = MediaStore.Images.Media.getBitmap(this.getContentResolver(), uri);
                    }

                    try {

                        ExecutorService executor = Executors.newSingleThreadExecutor();
                        Handler handler = new Handler(Looper.getMainLooper());

                        executor.execute(() -> {
                            try {
                                switch (upload) {
                                    case GALLERY_UPLOAD:
                                        exampleUpload.getResultFromGallery(gallery_file);
                                        break;
                                    case PHOTO_A_UPLOAD:
                                        model.faces.setFaceA(gallery_file);
                                        break;
                                    case PHOTO_B_UPLOAD:
                                        model.faces.setFaceB(gallery_file);
                                        break;
                                }

                            } catch (Exception e) {
                                Log.e(TAG, e.toString());
                                handler.post(() -> {
                                    String err = (e.getMessage().length() >= 800) ? e.getMessage().substring(0, 800) : e.getMessage();
                                    Toast t = Toast.makeText(getApplicationContext(), err, Toast.LENGTH_LONG);
                                    t.show();
                                    resultTextField.setText("Exception");
                                });
                            }
                            switch (upload) {
                                case GALLERY_UPLOAD:
                                    handler.post(this.model.result::loadResult);
                                    break;
                                case PHOTO_A_UPLOAD:
                                case PHOTO_B_UPLOAD:
                                    break;
                            }

                        });
                        switch (upload) {
                            case PHOTO_A_UPLOAD:
                                break;
                            case PHOTO_B_UPLOAD:
                                break;
                        }
                    } catch (Exception e) {
                        Log.e(TAG, e.toString());
                        throw new RuntimeException(e);
                    }
                } catch (IOException e) {
                    Log.e(TAG, e.toString());
                    resultTextField.setText(e.getMessage());
                    e.printStackTrace();
                }
            });
    private void openCamera(Boolean isPhoto) {
        // Check if target is set
        if (!isDoctypeSet()) { return; }

        // Open Camera Activity
        Intent intent;
        intent = new Intent(getApplicationContext(), CameraActivity.class);
        intent.putExtra("isPhoto", isPhoto);
        mStartCameraActivity.launch(intent);

    }
    // Document camera activity
    ActivityResultLauncher<Intent> mStartCameraActivity = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK) {
                    if (CameraActivity.isPhoto) {
                        CompletableFuture.runAsync(() -> {
                                    Session.instance.processImage(Photo);
                                    MainActivity.Photo = null;
                                })

                                .thenRunAsync(() -> {
                                    model.result.loadResult();
                                }, ContextCompat.getMainExecutor(this));
                    }
                    else {
                        model.result.loadResult();
                    }
                }
            });
    // Photo taking
    ActivityResultLauncher<Uri> mTakePhoto = registerForActivityResult(
            new ActivityResultContracts.TakePicture(),
            success -> {
                if (!success || pendingPhotoUri == null) {
                    resultTextField.setText("");
                    return;
                }
                CompletableFuture.runAsync(() -> {
                    try {
                        resultTextField.setText("Recognizing...");
                        Bitmap bmp = MediaStore.Images.Media.getBitmap(
                                getContentResolver(), pendingPhotoUri);
                        OCRStudioSDKImage image = Session.imageFromBitmap(bmp);
                        Session.instance.processImage(image);
                    } catch (Exception e) {
                        Log.e(TAG, "take photo process error", e);
                    }
                }).thenRunAsync(() -> model.result.loadResult(),
                        ContextCompat.getMainExecutor(this));
            });

    private Uri createTempImageUri() {
        try {
            java.io.File file = java.io.File.createTempFile("ocr_photo_", ".jpg", getCacheDir());
            return androidx.core.content.FileProvider.getUriForFile(
                    this, getPackageName() + ".fileprovider", file);
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }
    /**
     * Result live data observer
     * @param targets
     */
    private void onResultDataChanged(@NonNull List<ResultModel.ResultData> targets){
        Log.w(TAG,"onResultDataChanged "+ targets);
        resultTextField.setText("");
        adapter.setData(targets);
        adapter.notifyDataSetChanged();
        if(targets.isEmpty()) { //Case - empty result
            sessionToolbar.setVisibility(VISIBLE);
            resultToolbar.setVisibility(GONE);
            return;
        }
        else if(targets.size() == 1) { //Case - single document recognized
            ResultModel.ResultData target = targets.get(0);
            // Show/Hide toolbars (according to the result success)
            sessionToolbar.setVisibility(target.isEmpty() ? VISIBLE : GONE);
            resultToolbar.setVisibility(target.isEmpty() ? GONE : VISIBLE);
            resultTextField.setVisibility(VISIBLE);
            if(target.name.isEmpty())
                resultTextField.setText(target.docType);
            else
                resultTextField.setText(target.name);

            // Hide NFC button if document doesn't have RFID
            if (!target.isEmpty() && target.hasRFID)
                btnNfcActivate.setVisibility(VISIBLE);
            else
                btnNfcActivate.setVisibility(GONE);
        }
        else {// Case - multiple doc recognized
            sessionToolbar.setVisibility(GONE);
            resultToolbar.setVisibility(VISIBLE);
            btnNfcActivate.setVisibility(GONE);
            resultTextField.setText("Multiple documents");
        }
    }

    private void openTargetSelector() {
        final String[] documents = Engine.getDocumentsList();
        AlertDialog.Builder builder = new AlertDialog.Builder(MainActivity.this);
        builder.setTitle("Select mode:mask");

        //Custom list with text modes
        if (!getTextModes().isEmpty()){
            View dialogView = LayoutInflater.from(builder.getContext()).inflate(R.layout.dialog_text_modes, null);
            RadioGroup toggleGroup = dialogView.findViewById(R.id.toggleGroup);
            LinearLayout checkboxContainer = dialogView.findViewById(R.id.checkboxContainer);

            List<String> textModes = getTextModes();

            LinkedHashSet<String> modes = new LinkedHashSet<>();
            LinkedHashSet<String> masks = new LinkedHashSet<>();

            for (String textMode : textModes) {
                String[] parts = textMode.split(maskDocSeparator.toString());
                modes.add(parts[0]); //Parsing mode
                masks.add(parts[1]); //Parsing mask
            }

            //Modes section
            for (String modeName : modes) {
                RadioButton radioButton = new RadioButton(builder.getContext());
                radioButton.setLayoutParams(
                        new RadioGroup.LayoutParams(
                        0, RadioGroup.LayoutParams.WRAP_CONTENT, 1.0f)
                );

                radioButton.setText(modeName);
                radioButton.setId(View.generateViewId());
                radioButton.setGravity(android.view.Gravity.CENTER);

                //Pseudo switch appearance of widget
                radioButton.setButtonDrawable(null);
                radioButton.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, android.R.drawable.btn_radio);

                //Restoring chosen mode if there was any
                if (modeName.equals(SettingsStore.currentMode))
                    radioButton.setChecked(true);

                toggleGroup.addView(radioButton);
            }

            //Masks section
            List<CheckBox> checkBoxList = new ArrayList<>();
            for (String maskName : masks) {
                CheckBox checkBox = new CheckBox(builder.getContext());
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);

                params.bottomMargin = (int) (8 * builder.getContext().getResources().getDisplayMetrics().density);
                checkBox.setLayoutParams(params);
                checkBox.setText(maskName);

                //Restoring checked masks if there were any
                if (SettingsStore.currentMask != null && SettingsStore.currentMask.contains(maskName))
                    checkBox.setChecked(true);

                checkboxContainer.addView(checkBox);
                checkBoxList.add(checkBox);
            }

            builder.setView(dialogView);
            builder.setPositiveButton("OK", (dialog, which) -> {
                int checkedId = toggleGroup.getCheckedRadioButtonId();
                RadioButton selectedButton = dialogView.findViewById(checkedId);
                if (selectedButton != null)
                    SettingsStore.SetMode(selectedButton.getText().toString());

                ArrayList<String> selectedMasks = new ArrayList<>();
                for (CheckBox cb : checkBoxList) {
                    if (cb.isChecked())
                        selectedMasks.add(cb.getText().toString());
                }
                SettingsStore.SetMask(selectedMasks);
            });
            builder.setNegativeButton("Cancel", null);

            builder.show();
            SettingsStore.SetCurrentSessionType("text_recognition");
            return;
        }

        //Regular list with documents
        builder.setItems(documents, (dialog, item) -> {
            String docMask = documents[item];
            int separator = docMask.indexOf(maskDocSeparator);
            String currentMode = docMask.substring(0, separator);
            String currentMask = docMask.substring(separator + 1);
            resultTextField.setText(MessageFormat.format("{0}{1}{2}", currentMode, maskDocSeparator, currentMask));
            ArrayList<String> mask_from_menu = new ArrayList<>(Arrays.asList(currentMask));
            SettingsStore.SetMode(currentMode);
            SettingsStore.SetMask(mask_from_menu);
            SettingsStore.SetCurrentSessionType("document_recognition");
        });

        builder.setPositiveButton("Cancel", (dialogInterface, i) -> dialogInterface.dismiss());

        builder.setCancelable(true);
        AlertDialog alert = builder.create();
        alert.show();
    }

    private boolean isDoctypeSet() {
        if (SettingsStore.currentMode.isEmpty() && !"liveness_detection".equals(SettingsStore.currentSessionType)) {
            AlertDialog.Builder dialogBuilder = new AlertDialog.Builder(this);
            dialogBuilder.setTitle("Warning");
            dialogBuilder.setMessage("Firstly choose doctype in menu");
            dialogBuilder.setPositiveButton("Ok", (dialog, which) -> {
            });
            AlertDialog dialog = dialogBuilder.create();
            dialog.show();
            return false;
        }
        return true;
    }

}
