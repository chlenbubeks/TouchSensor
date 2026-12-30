package com.nodeframe.mobile;

/** The closest TouchDesigner operator for each TouchSensor node. */
final class NodeReference {
    private static final String GUIDE = "https://docs.derivative.ca/";

    private NodeReference() { }

    static String url(GraphDocument.Type type) {
        if(type==GraphDocument.Type.MATH_GYRO)return "https://developer.android.com/develop/sensors-and-location/sensors/sensors_motion";
        if (type == GraphDocument.Type.SCREEN_IN || type == GraphDocument.Type.SCREEN_OUT
                || type == GraphDocument.Type.TOP_SCREEN_GRAB) {
            return page(type);
        }
        return GUIDE + page(type);
    }

    private static String page(GraphDocument.Type type) {
        return switch (type) {
            case TOP_REGION -> "Matte_TOP";
            case TOP_BALANCE -> "Level_TOP";
            case TOP_CLEANUP -> "Blur_TOP";
            case TOP_HUE_RANGE -> "HSV_Adjust_TOP";
            case TOP_MOTION_BLUR -> "Blur_TOP";
            case TOP_CARD -> "Fit_TOP";
            case TOP_MATTE_BARS -> "Rectangle_TOP";
            case TOP_CAMERA_MOVE, TOP_IMPACT -> "Transform_TOP";
            case TOP_ADD -> "Add_TOP";
            case TOP_ANALYZE -> "Analyze_TOP";
            case TOP_ANTI_ALIAS -> "Anti_Alias_TOP";
            case TOP_CHANNEL_MIX -> "Channel_Mix_TOP";
            case TOP_CHOP_TO -> "CHOP_to_TOP";
            case TOP_CONVOLVE -> "Convolve_TOP";
            case TOP_CUBE_MAP -> "Cube_Map_TOP";
            case TOP_DEPTH -> "Depth_TOP";
            case TOP_DIFFERENCE -> "Difference_TOP";
            case TOP_EMBOSS -> "Emboss_TOP";
            case TOP_FUNCTION -> "Function_TOP";
            case TOP_GLSL_MULTI -> "GLSL_Multi_TOP";
            case TOP_HSV_TO_RGB -> "HSV_to_RGB_TOP";
            case TOP_LAYER_MIX -> "Layer_Mix_TOP";
            case TOP_LAYOUT -> "Layout_TOP";
            case TOP_LIMIT -> "Limit_TOP";
            case TOP_LUMA_LEVEL -> "Luma_Level_TOP";
            case TOP_MATH -> "Math_TOP";
            case TOP_MOVIE_FILE_OUT -> "Movie_File_Out_TOP";
            case TOP_MULTIPLY -> "Multiply_TOP";
            case TOP_NORMAL_MAP -> "Normal_Map_TOP";
            case TOP_OVER -> "Over_TOP";
            case TOP_PROJECTION -> "Projection_TOP";
            case TOP_REMAP -> "Remap_TOP";
            case TOP_REORDER -> "Reorder_TOP";
            case TOP_RGB_TO_HSV -> "RGB_to_HSV_TOP";
            case TOP_SCREEN -> "Screen_TOP";
            case TOP_SPECTRUM -> "Spectrum_TOP";
            case TOP_SSAO -> "SSAO_TOP";
            case TOP_SUBTRACT -> "Subtract_TOP";
            case TOP_TONE_MAP -> "Tone_Map_TOP";
            case TOP_VIDEO_STREAM_IN -> "Video_Stream_In_TOP";
            case TOP_VIDEO_STREAM_OUT -> "Video_Stream_Out_TOP";
            case TOP_WEB_RENDER -> "Web_Render_TOP";
            case VIDEO, IMAGE -> "Movie_File_In_TOP";
            case TRANSFORM -> "Transform_TOP";
            case MIRROR -> "Mirror_TOP";
            case OUTPUT -> "Out_TOP";
            case BLOB_TRACK -> "Blob_Track_TOP";
            case CHROMA_KEY -> "Chroma_Key_TOP";
            case BLUR -> "Blur_TOP";
            case LEVEL, INVERT -> "Level_TOP";
            case HSV_ADJUST -> "HSV_Adjust_TOP";
            case EDGE_DETECT -> "Edge_TOP";
            case PIXELATE -> "Resolution_TOP";
            case THRESHOLD -> "Threshold_TOP";
            case NULL -> "Null_TOP";
            case COMPOSITE -> "Composite_TOP";
            case SWITCH -> "Switch_TOP";
            case SELECT -> "Select_TOP";
            case CACHE -> "Cache_TOP";
            case FEEDBACK -> "Feedback_TOP";
            case TIME_MACHINE -> "Time_Machine_TOP";
            case DISPLACE -> "Displace_TOP";
            case NOISE -> "Noise_TOP";
            case RAMP -> "Ramp_TOP";
            case CONSTANT -> "Constant_TOP";
            case CIRCLE -> "Circle_TOP";
            case RECTANGLE -> "Rectangle_TOP";
            case TEXT -> "Text_TOP";
            case CROP -> "Crop_TOP";
            case FIT -> "Fit_TOP";
            case FLIP -> "Flip_TOP";
            case RESOLUTION -> "Resolution_TOP";
            case TILE -> "Tile_TOP";
            case CORNER_PIN -> "Corner_Pin_TOP";
            case LENS_DISTORT -> "Lens_Distort_TOP";
            case BLOOM -> "Bloom_TOP";
            case LUMA_BLUR -> "Luma_Blur_TOP";
            case MONOCHROME -> "Monochrome_TOP";
            case RGB_KEY -> "RGB_Key_TOP";
            case MATTE -> "Matte_TOP";
            case LOOKUP -> "Lookup_TOP";
            case OPTICAL_FLOW -> "Optical_Flow_TOP";
            case SLOPE -> "Slope_TOP";
            case GLSL, PLUGIN -> "GLSL_TOP";
            case TEXTURE_3D -> "Texture_3D_TOP";
            case DEVICE_IN -> "Video_Device_In_TOP";
            case CHECKERBOARD, GRID -> "Tile_TOP";
            case KALEIDOSCOPE -> "Mirror_TOP";
            case SHARPEN -> "Blur_TOP";
            case CHANNEL_SHUFFLE -> "Reorder_TOP";
            case POSTERIZE, ALPHA_LEVELS -> "Level_TOP";
            case GEO_BOX -> "Box_SOP";
            case GEO_SPHERE -> "Sphere_SOP";
            case GEO_PLANE -> "Grid_SOP";
            case GEO_CYLINDER -> "Tube_SOP";
            case GEO_TORUS -> "Torus_SOP";
            case GEO_TRANSFORM -> "Transform_SOP";
            case GEO_MERGE -> "Merge_SOP";
            case GEO_COLOR -> "Point_SOP";
            case GEO_NULL -> "Null_SOP";
            case GEO_SWITCH -> "Switch_SOP";
            case GEO_COPY -> "Copy_SOP";
            case GEO_MIRROR, GEO_ALIGN, GEO_SHEAR -> "Transform_SOP";
            case GEO_SUBDIVIDE -> "Subdivide_SOP";
            case GEO_WELD -> "Fuse_SOP";
            case GEO_FLAT_NORMALS -> "Facet_SOP";
            case GEO_REVERSE -> "Reverse_SOP";
            case GEO_TRIANGLE_FILTER -> "Delete_SOP";
            case GEO_TWIST, GEO_BEND, GEO_TAPER, GEO_SPHERIZE -> "Twist_SOP";
            case GEO_GRID -> "Grid_SOP";
            case GEO_DISK -> "Circle_SOP";
            case GEO_CONE, GEO_CAPSULE -> "Tube_SOP";
            case GEO_ICOSPHERE, GEO_SUPERELLIPSOID -> "Sphere_SOP";
            case GEO_RENDER -> "Render_TOP";
            case MATH_CONSTANT -> "Constant_CHOP";
            case MATH_NULL, AUDIO_NULL -> "Null_CHOP";
            case MATH_OP, MATH_RANGE, MATH_MIX -> "Math_CHOP";
            case MATH_CLAMP, MATH_QUANTIZE -> "Limit_CHOP";
            case MATH_LOGIC, MATH_COMPARE -> "Logic_CHOP";
            case MATH_TRIG -> "Function_CHOP";
            case MATH_RANDOM -> "Noise_CHOP";
            case MATH_PYTHON -> "Script_CHOP";
            case MATH_TABLE, TOP_TABLE -> "Table_DAT";
            case GEO_GLB -> "File_In_SOP";
            case GEO_FIELD -> "Point_SOP";
            case AUDIO_BAND -> "Audio_Filter_CHOP";
            case MATH_GYRO -> "Device_In_CHOP";
            case MATH_PAD -> "Panel_CHOP";
            case MATH_TIMELINE -> "Timer_CHOP";
            case MATH_ANIMATION -> "Keyframe_CHOP";
            case MATH_BEAT -> "Beat_CHOP";
            case MATH_SEQUENCER -> "Pattern_CHOP";
            case TOP_PARTICLES -> "Palette:particlesGpu";
            case TOP_MONTAGE -> "Cross_TOP";
            case LFO, AUDIO_LFO -> "LFO_CHOP";
            case AUDIO_IN -> "Audio_Device_In_CHOP";
            case AUDIO_FILE -> "Audio_File_In_CHOP";
            case AUDIO_ANALYZE -> "Analyze_CHOP";
            case AUDIO_OUT -> "Audio_Device_Out_CHOP";
            case AUDIO_COUNT -> "Count_CHOP";
            case SCREEN_IN, TOP_SCREEN_GRAB -> "https://developer.android.com/media/grow/media-projection";
            case SCREEN_OUT -> "https://developer.android.com/reference/android/view/WindowManager.LayoutParams#TYPE_APPLICATION_OVERLAY";
        };
    }
}
