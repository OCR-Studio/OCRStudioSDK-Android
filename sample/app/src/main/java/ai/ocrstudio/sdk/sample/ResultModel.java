/*
  Copyright (c) 2024-2026, OCR Studio
  All rights reserved.
*/

package ai.ocrstudio.sdk.sample;

import static ai.ocrstudio.sdk.sample.SettingsStore.currentSessionType;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.util.Log;

import androidx.lifecycle.MutableLiveData;

import ai.ocrstudio.sdk.sample.nfc.FaceImageError;
import ai.ocrstudio.sdk.sample.nfc.FaceImageSuccess;
import ai.ocrstudio.sdk.sample.nfc.PassportData;
import ai.ocrstudio.sdk.sample.nfc.PassportKey;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * RECOGNITION RESULT VIEW LOGIC IMPLEMENTATION
 * TO USE AS A PART OF A VIEWMODEL
 */

public class ResultModel {
    private final String TAG = "myapp.ResultModel";

    //----------------------------------------------------------------------------------------------
    // DATA
    public static class ResultData {
        public String docType = "";
        public String name = "";
        public Bitmap photo = null;
        public PassportKey passportKey = null;
        public Boolean hasRFID = null;
        // Items
        public ArrayList<ResultItem> mData = new ArrayList<>();// data items

        public boolean isEmpty() { return mData.isEmpty(); }

        public void addItem(ResultItem item) {
            mData.add(item);
        }

        // COPY CONSTRUCTOR
        public ResultData copy(){
            ResultData data = new ResultData();
            data.docType    = docType;
            data.photo      = photo;
            data.passportKey= passportKey;
            data.mData      = mData;
            data.hasRFID    = hasRFID;
            data.name       = name;
            return data;
        }
    }
    public MutableLiveData<List<ResultData>> resultData = new MutableLiveData<>(new ArrayList<>());


    //----------------------------------------------------------------------------------------------
    // INITIALIZATION
    /** CONSTRUCTOR  */
    public ResultModel(){
        Log.d(TAG, "constructor");

    }
    /** DESTRUCTOR
     * must be called in ViewModel.onCleared() */
    public void onCleared() {
        Log.d(TAG, "destructor onCleared");
    }

    //----------------------------------------------------------------------------------------------
    // ACTIONS
    public void clear(){
        Log.e(TAG, "--- clear result");
        // Update live data
        resultData.setValue(new ArrayList<ResultData>());
    }

    /**
     *  Loads a successful document recognition result from ResultStore
     *  so ResultStore must be filled
     */
    public void loadResult(){
        Log.d(TAG, "loadResult");
        List<ResultData> targets = new ArrayList<>();
        for (ResultStore.TargetResult target : ResultStore.instance.targets) {

            ResultData data = new ResultData();

            // Get data from ResultStore
            Map<String, ResultStore.TargetResult.FieldInfo> fields = target.getFields();
            Map<String, ResultStore.TargetResult.FieldInfo> fraud_fields = target.getFraudFields();
            Map<String, ResultStore.TargetResult.FieldInfo> images = target.getImages();

            // Get docType and its name
            data.docType = target.getType();
            data.name = target.getName();

            // Check if document found
            if (data.docType.isEmpty()) {
                data.docType = "Document not found";
            } else {
                // Get RFID presence
                data.hasRFID = target.hasRFID();

                // Add first section to result view
                if (data.name.isEmpty())
                    data.addItem(new ResultItemSection(data.docType));
                else
                    data.addItem(new ResultItemSection(data.docType + " \n(" + data.name + ")"));


                Map<String, ResultStore.TargetResult.FieldInfo> sortedFields = new LinkedHashMap<>();
                //Sorting text fields by key
                if (currentSessionType.equals("text_recognition")) {
                    List<Map.Entry<String, ResultStore.TargetResult.FieldInfo>> entryList = new ArrayList<>(fields.entrySet());

                    entryList.sort((first, second) -> {
                        int firstNumber = Integer.parseInt(first.getKey().trim());
                        int secondNumber = Integer.parseInt(second.getKey().trim());
                        return Integer.compare(firstNumber, secondNumber);
                    });

                    // Filling sorted fields
                    for (Map.Entry<String, ResultStore.TargetResult.FieldInfo> entry : entryList) {
                        sortedFields.put(entry.getKey(), entry.getValue());
                    }

                    // Add sorted fields to data
                    for (Map.Entry<String, ResultStore.TargetResult.FieldInfo> set : sortedFields.entrySet()) {
                        data.addItem(new ResultItemField(set.getKey(), set.getValue()));
                    }
                } else {
                    // Add unsorted fields to data
                    for (Map.Entry<String, ResultStore.TargetResult.FieldInfo> set : fields.entrySet()) {
                        data.addItem(new ResultItemField(set.getKey(), set.getValue()));
                    }
                }

                // Add first section to result view
                if (!fraud_fields.isEmpty()) {
                    data.addItem(new ResultItemSection("Fraud Attempt Fields"));

                    // Add fields to data
                    for (Map.Entry<String, ResultStore.TargetResult.FieldInfo> set : fraud_fields.entrySet()) {
                        data.addItem(new ResultItemField(set.getKey(), set.getValue()));
                    }
                }

                // Add images to data
                if (!images.isEmpty()) {
                    data.addItem(new ResultItemSection("Images"));
                    for (Map.Entry<String, ResultStore.TargetResult.FieldInfo> set : images.entrySet()) {
                        data.addItem(new ResultItemImage(set.getKey(), set.getValue()));
                    }
                }

                // PHOTO
                if (images.containsKey("photo")) {
                    // Fill document photo
                    String faceAObject = Objects.requireNonNull(images.get("photo")).value;
                    byte[] bytes = Base64.decode((String) faceAObject, Base64.DEFAULT);
                    data.photo = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                } else {
                    data.photo = null;
                }

                // PASSPORT KEY
                try {
                    data.passportKey = new PassportKey(
                            fields.get("mrz_number").value,
                            PassportKey.dateFrom_DD_MM_YYYY(
                                    fields.get("mrz_expiry_date").value),
                            PassportKey.dateFrom_DD_MM_YYYY(
                                    fields.get("mrz_birth_date").value)
                    );
                    Log.d(TAG, data.passportKey.toString());
                } catch (Exception e) {
                    Log.e(TAG, "MRZ parsing error " + e.getMessage());
                    data.passportKey = null;
                }
            }
            targets.add(data);
        }
        // Update live data
        resultData.setValue(targets);
    }

    /**
     *  Appends a successful nfc-reading
     */
    public void appendNfcResult(PassportData passportData, SessionNfcResult verificationResult){
            Log.e(TAG, "appendNfcResult");
            // Get current data
            List<ResultData> targets = new ArrayList<>(Objects.requireNonNull(resultData.getValue()));
            if (passportData == null || targets.size() != 1) return; //NFC working only for the single document
            ResultData data = targets.get(0).copy();

            // APPEND PASSPORT DATA
            data.addItem(new ResultItemSection("NFC Data"));
            // MRZ info
            data.addItem(new ResultItemField(
                    "MRZ",
                    passportData.mrzInfo.toString(),
                    null, null
            ));


            // Face Images
            passportData.faceImages.forEach(faceImage -> {
                // SUCCESSFUL IMAGES
                if (faceImage instanceof FaceImageSuccess) {
                    HashMap<String, String> attr = new HashMap<>();
                    ResultItemImage item = new ResultItemImage(
                            "NFC-photo",
                            ((FaceImageSuccess) faceImage).bitmap,
                            attr
                    );
                    attr.put("size", item.bitmap.getWidth() + "x" + item.bitmap.getHeight());
                    data.addItem(item);
                }
                // INCORRECT IMAGES
                if (faceImage instanceof FaceImageError) {
                    data.addItem(new ResultItemField(
                            "NFC-photo",
                            ((FaceImageError) faceImage).error,
                            null,
                            null
                    ));
                }
            });

            // APPEND VERIFICATION RESULT
            if (verificationResult != null) {
                data.addItem(new ResultItemSection("NFC Verification"));
                // SUCCESS
                if (verificationResult instanceof SessionNfcResultSuccess) {
                    SessionNfcResultSuccess result = (SessionNfcResultSuccess) verificationResult;
                    // MRZ check
                    data.addItem(
                            new ResultItemField(
                                    "RFID fraud attempt",
                                    formatFraudTestValue(result.rfidCheck),// value
                                    result.rfidCheck != null,//accepted
                                    null
                            )
                    );

                }
                // ERROR
                if (verificationResult instanceof SessionNfcResultError) {
                    SessionNfcResultError result = (SessionNfcResultError) verificationResult;
                    data.addItem(
                            new ResultItemField(
                                    "Error",
                                    result.error,// value
                                    null,//accepted
                                    null
                            )
                    );
                }
            }
        // Update data state
        targets.set(0, data);
        resultData.setValue(targets);
    }

    private static String formatFraudTestValue(String value){
        if(value==null)return "test skipped";
        return value;
    }

}
