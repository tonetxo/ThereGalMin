# ThereGalMin - Aplicación móbil de theremin

## Vista xeral do proxecto

ThereGalMin é unha aplicación web de theremin móbil que utiliza visión por computador e síntese de audio para crear un instrumento musical controlado por xestos. A aplicación aproveita as cámaras dianteira e traseira do dispositivo para detectar movementos das mans e a apertura da boca para controlar o ton e o volume respectivamente.

### Características principais:
- **Control de xestos con dúas cámaras**: A cámara traseira detecta a distancia da man para o control do ton, a cámara dianteira detecta a apertura da boca para o control do volume
- **Síntese de audio en tempo real**: Oscilador baseado na API Web Audio con varias opcións de forma de onda (seno, triángulo, dente de serra, cadrado)
- **Detección baseada en IA**: Usa a API MediaPipe Vision de Google para a detección de puntos de referencia da man e da cara
- **Interface responsiva**: Interface moderna de React con estilo Tailwind CSS
- **Optimizado para móbil**: Deseñado para dispositivos móbiles con controles táctiles e deseño responsivo

### Tecnoloxías utilizadas:
- **Frontend**: React 19, TypeScript, Tailwind CSS
- **Audio**: Web Audio API
- **Visión por computador**: Tarefas MediaPipe Vision (modelos de detección de man e cara)
- **Ferramentas de construción**: Vite, ESBuild
- **Estilo**: Tailwind CSS v4 con compilación JIT

## Arquitectura

### Compontentes principais:
1. **ThereminEngine.ts**: Motor de síntese de audio usando Web Audio API
   - Oscilador con tipos de forma de onda configurables
   - Rango de frecuencia desde C3 (130Hz) até C6 (1047Hz)
   - Transicións suaves de ton e volume usando curvas exponenciais

2. **useHandDetection.ts**: Hook para a detección de puntos de referencia da man
   - Usa o modelo MediaPipe Hand Landmarker
   - Calcula o tamaño da man en relación coa distancia á cámara
   - Detección limitada a ~8 FPS para mellor rendemento

3. **useFaceDetection.ts**: Hook para a detección de cara/boca
   - Usa o modelo MediaPipe Face Landmarker
   - Detecta a forma de fusión jawOpen para o control do volume
   - Alternativa aos valores medidos directamente dos puntos de referencia

4. **App.tsx**: Componte principal da aplicación
   - Xestiona os fluxos de cámara e os bucles de detección
   - Controla o estado da aplicación (inactivo/cargando/reproducindo)
   - Proporciona interface para a selección da forma de onda e retroalimentación en tempo real

### Procesamento de audio:
- Ton controlado pola distancia da man á cámara traseira (0-1 normalizado)
- Volume controlado pola apertura da boca detectada na cámara dianteira (0-1 normalizado)
- Mapeamento exponencial de frecuencias para a precisión das notas musicais
- Transicións suaves usando AudioParam.setTargetAtTime()

### Tubaxe de visión por computador:
- Modelos MediaPipe cargados desde CDN (baseados en WASM)
- Intervalos de detección limitados para equilibrar precisión e rendemento
- Configuración de dúas cámaras con alternativa a cámara única se fose necesario
- Procesamento en tempo real dos puntos de referencia para recoñecemento de xestos

## Construción e execución

### Requisitos previos:
- Node.js (recoméndase v18 ou posterior)
- Xestor de paquetes npm ou yarn

### Configuración de desenvolvemento:
```bash
# Instalar dependencias
npm install

# Iniciar servidor de desenvolvemento
npm run dev

# A aplicación estará dispoñible en http://localhost:5173
```

### Construción de produción:
```bash
# Crear construción de produción
npm run build

# Previsualizar construción de produción localmente
npm run preview
```

### Configuración:
- A aplicación está configurada como construción dun único ficheiro usando `vite-plugin-singlefile`
- Resolución da cámara: 320x240 a 15 FPS para rendemento óptimo
- Intervalo de detección: 120ms (~8 FPS) para equilibrar precisión e rendemento
- Contexto de audio inicializado coa interacción do usuario para cumprir cos requisitos de reprodución automática do navegador

## Instrucións de uso

### Iniciar o theremin:
1. Conceder permisos de cámara cando sexa solicitado
2. Posicione o seu dispositivo para que a cámara traseira vexa a súa man
3. Posicione a súa cara diante da cámara dianteira
4. Mova a man máis preto/lonxe da cámara traseira para controlar o ton
5. Abra/peche a boca para controlar o volume

### Controis:
- **Ton**: Distancia da man á cámara traseira (máis preto = ton máis alto)
- **Volume**: Apertura da boca detectada pola cámara dianteira (máis aberta = máis forte)
- **Forma de onda**: Seleccione entre ondas seno, triángulo, dente de serra ou cadradas
- **Parar**: Deter o theremin e liberar os recursos da cámara

### Solución de problemas:
- Asegúrese de que ambas as cámaras sexan accesibles e non estean en uso por outras aplicacións
- Boas condicións de iluminación melloran a precisión da detección
- A aplicación podería non funcionar correctamente en ambientes incrustados/iframe
- O primeiro uso require descargar modelos de IA (~5MB en total)

## Convencións de desenvolvemento

### Estilo de código:
- TypeScript con modo estrito activado
- Hooks de React seguindo as boas prácticas oficiais
- Integración de ESLint e Prettier (implícita na estrutura do proxecto)
- Arquitectura baseada en compoñentes cunha clara separación de preocupacións

### Consideracións de rendemento:
- Procesamento de visión por computador limitado para evitar caída de fotogramas
- Actualizacións eficientes dos parámetros de audio usando Web Audio API
- Adecuada limpeza dos fluxos de medios e contextos de audio
- Renderizado optimizado con React.memo onde sexa axeitado

### Internacionalización:
- Interface en galego (con algúns mensaxes de erro en inglés)
- Potencial para expansión da localización

## Estrutura de ficheiros
```
src/
├── App.tsx                 # Componte principal da aplicación
├── main.tsx               # Punto de entrada
├── index.css              # Estilos globais
├── audio/
│   └── ThereminEngine.ts  # Implementación da síntese de audio
├── hooks/
│   ├── useHandDetection.ts # Lóxica de detección de mans
│   └── useFaceDetection.ts # Lóxica de detección de cara
└── utils/
    └── cn.ts              # Utilidade para mesturar nomes de clase
```

## Dependencias
- **@mediapipe/tasks-vision**: Modelos de visión por computador para detección de man e cara
- **react, react-dom**: Framework de interface
- **tailwindcss**: Framework de estilo
- **clsx, tailwind-merge**: Clases de utilidade para estilo condicional
- **Ecosistema Vite**: Ferramentas de construción e servidor de desenvolvemento

## Consideracións de seguridade
- Require permiso explícito do usuario para acceso á cámara
- A inicialización do contexto de audio require interacción do usuario
- Execútase nun contexto seguro (HTTPS/localhost) debido aos requisitos de Web Audio API
- Modelos MediaPipe cargados desde fontes confiables de CDN