# GalTheremin - Mobile Theremin Application

## Project Overview

GalTheremin is a web-based mobile theremin application that uses computer vision and audio synthesis to create a gesture-controlled musical instrument. The application leverages the device's front and rear cameras to detect hand movements and mouth opening to control pitch and volume respectively.

### Key Features:
- **Dual-camera gesture control**: Rear camera detects hand distance for pitch control, front camera detects mouth opening for volume control
- **Real-time audio synthesis**: Web Audio API-based oscillator with multiple waveform options (sine, triangle, sawtooth, square)
- **AI-powered detection**: Uses Google's MediaPipe Vision API for hand and face landmark detection
- **Responsive UI**: Modern React interface with Tailwind CSS styling
- **Mobile-optimized**: Designed for mobile devices with touch controls and responsive layout

### Technologies Used:
- **Frontend**: React 19, TypeScript, Tailwind CSS
- **Audio**: Web Audio API
- **Computer Vision**: MediaPipe Vision Tasks (hand and face landmarker models)
- **Build Tools**: Vite, ESBuild
- **Styling**: Tailwind CSS v4 with JIT compilation

## Architecture

### Core Components:
1. **ThereminEngine.ts**: Audio synthesis engine using Web Audio API
   - Oscillator with configurable waveform types
   - Frequency range from C3 (130Hz) to C6 (1047Hz)
   - Smooth pitch and volume transitions using exponential curves

2. **useHandDetection.ts**: Hook for hand landmark detection
   - Uses MediaPipe Hand Landmarker model
   - Calculates hand size relative to distance from camera
   - Throttled detection at ~8 FPS for performance

3. **useFaceDetection.ts**: Hook for face/mouth detection
   - Uses MediaPipe Face Landmarker model
   - Detects jawOpen blendshape for volume control
   - Fallback to raw landmark measurements

4. **App.tsx**: Main application component
   - Manages camera streams and detection loops
   - Controls application state (idle/loading/playing)
   - Provides UI for waveform selection and real-time feedback

### Audio Processing:
- Pitch controlled by hand distance from rear camera (0-1 normalized)
- Volume controlled by mouth opening detected on front camera (0-1 normalized)
- Exponential frequency mapping for musical note accuracy
- Smooth transitions using AudioParam.setTargetAtTime()

### Computer Vision Pipeline:
- MediaPipe models loaded from CDN (WASM-based)
- Throttled detection intervals to balance accuracy and performance
- Dual-camera setup with fallback to single camera if needed
- Real-time landmark processing for gesture recognition

## Building and Running

### Prerequisites:
- Node.js (v18 or later recommended)
- npm or yarn package manager

### Development Setup:
```bash
# Install dependencies
npm install

# Start development server
npm run dev

# The application will be available at http://localhost:5173
```

### Production Build:
```bash
# Create production build
npm run build

# Preview production build locally
npm run preview
```

### Configuration:
- The application is configured as a single-file build using `vite-plugin-singlefile`
- Camera resolution: 320x240 at 15 FPS for optimal performance
- Detection interval: 120ms (~8 FPS) to balance accuracy and performance
- Audio context initialized on user interaction to comply with browser autoplay policies

## Usage Instructions

### Starting the Theremin:
1. Grant camera permissions when prompted
2. Position your device so the rear camera can see your hand
3. Position your face in front of the front camera
4. Move your hand closer/farther from the rear camera to control pitch
5. Open/close your mouth to control volume

### Controls:
- **Pitch**: Hand distance from rear camera (closer = higher pitch)
- **Volume**: Mouth opening detected by front camera (wider = louder)
- **Waveform**: Select from sine, triangle, sawtooth, or square waves
- **Stop**: Stop the theremin and release camera resources

### Troubleshooting:
- Ensure both cameras are accessible and not in use by other applications
- Good lighting conditions improve detection accuracy
- The application may not work properly in embedded/iframe environments
- First-time use requires downloading AI models (~5MB total)

## Development Conventions

### Code Style:
- TypeScript with strict mode enabled
- React hooks following official best practices
- ESLint and Prettier integration (implied by project structure)
- Component-based architecture with clear separation of concerns

### Performance Considerations:
- Throttled computer vision processing to prevent frame drops
- Efficient audio parameter updates using Web Audio API
- Proper cleanup of media streams and audio contexts
- Optimized rendering with React.memo where appropriate

### Internationalization:
- Spanish language UI (with some English error messages)
- Potential for localization expansion

## File Structure
```
src/
├── App.tsx                 # Main application component
├── main.tsx               # Entry point
├── index.css              # Global styles
├── audio/
│   └── ThereminEngine.ts  # Audio synthesis implementation
├── hooks/
│   ├── useHandDetection.ts # Hand detection logic
│   └── useFaceDetection.ts # Face detection logic
└── utils/
    └── cn.ts              # Utility for class name merging
```

## Dependencies
- **@mediapipe/tasks-vision**: Computer vision models for hand and face detection
- **react, react-dom**: UI framework
- **tailwindcss**: Styling framework
- **clsx, tailwind-merge**: Utility classes for conditional styling
- **Vite ecosystem**: Build tools and development server

## Security Considerations
- Requires explicit user permission for camera access
- Audio context initialization requires user interaction
- Runs in secure context (HTTPS/localhost) due to Web Audio API requirements
- MediaPipe models loaded from trusted CDN sources