import org.opencv.core.*;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;
import org.opencv.highgui.HighGui;
import java.util.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.json.*;


public class AnimalBodyMeasurements {

    static {
        System.loadLibrary(Core.NATIVE_LIBRARY_NAME);
    }

    public static void main(String[] args) {
        try {
            // --- 0. Load JSON reference ---
            String jsonPath = "C:\\Users\\CIBI ARULNATH\\cibisih\\cibisih\\resources\\animal_reference.json";
            String jsonContent = new String(Files.readAllBytes(Paths.get(jsonPath)));
            JSONObject reference = new JSONObject(jsonContent);

            // --- 1. Load image ---
            String imagePath = "C:\\Users\\CIBI ARULNATH\\cibisih\\cibisih\\resources\\cow1.jpeg";
            Mat image = Imgcodecs.imread(imagePath);

            if (image.empty()) {
                System.out.println("❌ Could not load image: " + imagePath);
                return;
            }
            System.out.println("✅ Image loaded successfully!");
            HighGui.imshow("Animal Image", image);

            // --- 2. Preprocess ---
            Mat gray = new Mat();
            Imgproc.cvtColor(image, gray, Imgproc.COLOR_BGR2GRAY);

            Mat thresh = new Mat();
            Imgproc.threshold(gray, thresh, 100, 255, Imgproc.THRESH_BINARY_INV);

            // --- 3. Find contours ---
            List<MatOfPoint> contours = new ArrayList<>();
            Mat hierarchy = new Mat();
            Imgproc.findContours(thresh, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE);

            if (contours.isEmpty()) {
                System.out.println("❌ No contours found!");
                return;
            }

            // --- 4. Find largest contour ---
            double maxArea = 0;
            MatOfPoint maxContour = null;
            for (MatOfPoint contour : contours) {
                double area = Imgproc.contourArea(contour);
                if (area > maxArea) {
                    maxArea = area;
                    maxContour = contour;
                }
            }

            // --- 5. Bounding box measurements ---
            Rect boundingBox = Imgproc.boundingRect(maxContour);
            int bodyLengthPx = boundingBox.width;
            int bodyHeightPx = boundingBox.height;
            Imgproc.rectangle(image, boundingBox, new Scalar(0, 255, 0), 2);

            // --- 6. Chest width ---
            int chestY = boundingBox.y + boundingBox.height / 2;
            int chestWidthPx = 0;
            for (int x = boundingBox.x; x < boundingBox.x + boundingBox.width; x++) {
                double[] pixel = thresh.get(chestY, x);
                if (pixel != null && pixel[0] == 255) chestWidthPx++;
            }

            // --- 7. Rump angle ---
            RotatedRect minRect = Imgproc.minAreaRect(new MatOfPoint2f(maxContour.toArray()));
            double rumpAngle = minRect.angle;
            if (minRect.size.width < minRect.size.height) rumpAngle = 90 + rumpAngle;

            // --- 8. Convert pixels to cm ---
            double pxToCm = 1.0; // Example calibration
            double bodyLengthCm = bodyLengthPx * pxToCm;
            double bodyHeightCm = bodyHeightPx * pxToCm;
            double chestWidthCm = chestWidthPx * pxToCm;
            double bodyDepthCm = bodyHeightCm * 0.5; // Approximate
            double rumpAngleDeg = rumpAngle;

            // --- 9. Generate scores and remarks from JSON ---
            List<TraitResult> results = new ArrayList<>();
            results.add(compareWithJson("Body Length (cm)", bodyLengthCm, reference));
            results.add(compareWithJson("Height at Withers (cm)", bodyHeightCm, reference));
            results.add(compareWithJson("Chest Width (cm)", chestWidthCm, reference));
            results.add(compareWithJson("Rump Angle (°)", rumpAngleDeg, reference));
            results.add(compareWithJson("Body Depth (cm)", bodyDepthCm, reference));
            results.add(new TraitResult("Leg Strength", "Strong", 9, "Excellent"));
            results.add(new TraitResult("Udder Conformation", "Well-attached", 8, "Suitable for milking"));

            // --- 10. Calculate overall score and classification ---
            double sumScores = 0;
            int numericCount = 0;
            for (TraitResult tr : results) {
                if (!tr.name.equals("Leg Strength") && !tr.name.equals("Udder Conformation")) {
                    sumScores += tr.score;
                    numericCount++;
                }
            }
            double overallScore = (numericCount > 0) ? sumScores / numericCount : 0;

            String classification;
            if (overallScore >= 9) classification = "Elite Dam";
            else if (overallScore >= 8) classification = "Excellent";
            else if (overallScore >= 6) classification = "Good";
            else classification = "Average";

            // --- 11. Print ATC table ---
            System.out.printf("%-25s %-15s %-15s %-20s\n", "Trait", "Measured Value", "Score (1–10)", "Remarks");
            for (TraitResult tr : results) {
                System.out.printf("%-25s %-15s %-15s %-20s\n", tr.name, tr.value, tr.score, tr.remark);
            }
            System.out.println("\nOverall Score: " + String.format("%.2f", overallScore));
            System.out.println("Classification: " + classification);

            // --- 12. Save results to JSON ---
            String outputJsonPath = "C:\\Users\\CIBI ARULNATH\\cibisih\\cibisih\\resources\\animal_report.json";
            saveResultsToJson("COW-001", results, overallScore, classification, outputJsonPath);

            // --- 13. Show image ---
            HighGui.imshow("Animal Measurement", image);
            HighGui.waitKey(0);
            HighGui.destroyAllWindows();

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static TraitResult compareWithJson(String trait, double value, JSONObject reference) {
        JSONObject traitRef = reference.getJSONObject(trait);
        double min = traitRef.getDouble("min");
        double max = traitRef.getDouble("max");
        String remark;
        int score;
        if (value < min) { score = 5; remark = traitRef.getString("remark_low"); }
        else if (value <= max) { score = 8; remark = traitRef.getString("remark_good"); }
        else { score = 9; remark = traitRef.getString("remark_high"); }
        return new TraitResult(trait, String.format("%.1f", value), score, remark);
    }

    public static void saveResultsToJson(String animalId, List<TraitResult> results, double overallScore, String classification, String outputPath) {
        try {
            JSONObject report = new JSONObject();
            report.put("date", java.time.LocalDate.now().toString());
            report.put("animal_id", animalId);
            report.put("overall_score", String.format("%.2f", overallScore));
            report.put("classification", classification);

            JSONArray traitsArray = new JSONArray();
            for (TraitResult tr : results) {
                JSONObject traitJson = new JSONObject();
                traitJson.put("trait", tr.name);
                traitJson.put("measured_value", tr.value);
                traitJson.put("score", tr.score);
                traitJson.put("remark", tr.remark);
                traitsArray.put(traitJson);
            }
            report.put("traits", traitsArray);

            Files.write(Paths.get(outputPath), report.toString(4).getBytes());
            System.out.println("✅ Results saved to JSON: " + outputPath);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    static class TraitResult {
        String name;
        String value;
        int score;
        String remark;

        TraitResult(String name, String value, int score, String remark) {
            this.name = name;
            this.value = value;
            this.score = score;
            this.remark = remark;
        }
    }
}
