#extension GL_OES_EGL_image_external : require
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform samplerExternalOES sCamera;
varying vec2 vTextureCoord;

void main() {
  gl_FragColor = texture2D(sCamera, vTextureCoord);
}