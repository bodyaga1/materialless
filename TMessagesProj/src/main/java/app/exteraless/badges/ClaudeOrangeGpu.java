package app.exteraless.badges;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLES30;
import android.opengl.GLUtils;
import android.opengl.Matrix;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Renderer of one trusted, packaged GLB. The offline packing step only
 * flattens node transforms into vertices and batches the original materials. */
final class ClaudeOrangeGpu {
    private static final String VERTEX = """
            #version 300 es
            layout(location=0) in vec3 position;
            layout(location=1) in vec3 normal;
            layout(location=2) in vec2 uv;
            uniform mat4 model, projection;
            out vec3 n;
            out vec2 texcoord;
            void main() {
                gl_Position = projection * model * vec4(position,1.0);
                n = mat3(model)*normal;
                texcoord=uv;
            }
            """;
    private static final String FRAGMENT = """
            #version 300 es
            precision highp float;
            in vec3 n;
            in vec2 texcoord;
            uniform sampler2D wool;
            uniform vec4 baseColor;
            uniform vec4 properties;
            uniform int textured;
            out vec4 result;
            const float PI=3.14159265;
            vec3 lighting(vec3 normal,vec3 base,vec3 light,float energy,float metal,float roughness,float coat,float coatRough) {
                vec3 v=vec3(0.,0.,1.);
                vec3 h=normalize(v+light);
                float nl=max(dot(normal,light),0.), nv=max(dot(normal,v),.001);
                float nh=max(dot(normal,h),0.), vh=max(dot(v,h),0.);
                float a=max(.045,roughness); a*=a;
                float a2=a*a;
                float d=a2/(PI*pow(nh*nh*(a2-1.)+1.,2.));
                float k=pow(roughness+1.,2.)/8.;
                float g=(nl/(nl*(1.-k)+k))*(nv/(nv*(1.-k)+k));
                vec3 f0=mix(vec3(.04),base,metal);
                vec3 f=f0+(1.-f0)*pow(1.-vh,5.);
                vec3 spec=d*g*f/max(4.*nl*nv,.001);
                float ca=max(.045,coatRough); ca=pow(ca,4.);
                float dc=ca/(PI*pow(nh*nh*(ca-1.)+1.,2.));
                float fc=.04+.96*pow(1.-vh,5.);
                return ((1.-f)*(1.-metal)*base/PI+spec+coat*dc*g*fc/max(4.*nl*nv,.001))*nl*energy;
            }
            void main() {
                vec3 normal=normalize(n);
                if (!gl_FrontFacing) normal=-normal;
                vec4 albedo=baseColor;
                if (textured==1) {
                    vec4 c=texture(wool,texcoord);
                    albedo*=vec4(pow(c.rgb,vec3(2.2)),c.a);
                }
                float m=properties.x,r=properties.y,c=properties.z,cr=properties.w;
                // Fixed, soft studio illumination. No random samples, screen-space
                // noise, or resolution-dependent changes between orientations.
                vec3 linear=albedo.rgb*(.25+.1*(1.-m));
                linear+=lighting(normal,albedo.rgb,normalize(vec3(-.6,.9,1.)),2.8,m,r,c,cr);
                linear+=lighting(normal,albedo.rgb,normalize(vec3(.9,.35,.8)),1.6,m,r,c,cr);
                linear+=lighting(normal,albedo.rgb,normalize(vec3(.2,.8,-1.)),2.3,m,r,c,cr);
                // Mild studio exposure with sRGB output; premultiplied surface alpha.
                vec3 rgb=pow(clamp(linear/(1.+.32*linear),0.,1.),vec3(1./2.2));
                result=vec4(rgb*albedo.a,albedo.a);
            }
            """;
    private final int program, texture;
    private final Mesh[] meshes;
    private final int modelUniform, projectionUniform, colorUniform, propertiesUniform, texturedUniform;
    private final float[] model=new float[16], projection=new float[16];

    private static final class Mesh {
        int vao,vbo,ibo,count,flags;
        final float[] color=new float[4], properties=new float[4];
    }

    ClaudeOrangeGpu(Context context) throws Exception {
        byte[] bytes;
        try (InputStream input=context.getAssets().open("seals/claude_orange.mesh")) {
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream(1200000);
            byte[] chunk=new byte[16384]; int n;
            while((n=input.read(chunk))!=-1) out.write(chunk,0,n);
            bytes=out.toByteArray();
        }
        ByteBuffer data=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if(data.getInt()!=0x324f4c43) throw new IllegalStateException("Invalid Claude mesh");
        int count=data.getInt(), length=data.getInt();
        if(count!=11 || length<1 || length>data.remaining()) throw new IllegalStateException("Invalid model sizes");
        byte[] png=new byte[length]; data.get(png);
        Bitmap bitmap=BitmapFactory.decodeByteArray(png,0,png.length);
        if(bitmap==null) throw new IllegalStateException("Missing model texture");
        int[] tex=new int[1];
        GLES30.glGenTextures(1,tex,0); texture=tex[0];
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,texture);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MIN_FILTER,GLES30.GL_LINEAR_MIPMAP_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_MAG_FILTER,GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_WRAP_S,GLES30.GL_REPEAT);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D,GLES30.GL_TEXTURE_WRAP_T,GLES30.GL_REPEAT);
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D,0,bitmap,0);
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
        bitmap.recycle();

        program=link();
        modelUniform=GLES30.glGetUniformLocation(program,"model");
        projectionUniform=GLES30.glGetUniformLocation(program,"projection");
        colorUniform=GLES30.glGetUniformLocation(program,"baseColor");
        propertiesUniform=GLES30.glGetUniformLocation(program,"properties");
        texturedUniform=GLES30.glGetUniformLocation(program,"textured");
        GLES30.glUseProgram(program);
        GLES30.glUniform1i(GLES30.glGetUniformLocation(program,"wool"),0);
        meshes=new Mesh[count];
        for(int i=0;i<count;i++) {
            Mesh mesh=new Mesh(); meshes[i]=mesh;
            int vertices=data.getInt(); mesh.count=data.getInt(); mesh.flags=data.getInt();
            if(vertices<1 || vertices>65535 || mesh.count<3 || mesh.count>200000 || mesh.count%3!=0)
                throw new IllegalStateException("Invalid mesh counts");
            for(int j=0;j<4;j++) mesh.color[j]=data.getFloat();
            for(int j=0;j<4;j++) mesh.properties[j]=data.getFloat();
            int[] handles=new int[1];
            GLES30.glGenVertexArrays(1,handles,0);mesh.vao=handles[0];
            GLES30.glBindVertexArray(mesh.vao);
            GLES30.glGenBuffers(1,handles,0);mesh.vbo=handles[0];
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER,mesh.vbo);
            int vb=vertices*32, ib=mesh.count*2;
            if(data.remaining()<vb+ib) throw new IllegalStateException("Truncated model");
            ByteBuffer verticesBuffer=ByteBuffer.allocateDirect(vb).order(ByteOrder.nativeOrder());
            ByteBuffer src=data.slice();src.limit(vb);verticesBuffer.put(src).flip();data.position(data.position()+vb);
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER,vb,verticesBuffer,GLES30.GL_STATIC_DRAW);
            for(int a=0;a<3;a++) GLES30.glEnableVertexAttribArray(a);
            GLES30.glVertexAttribPointer(0,3,GLES30.GL_FLOAT,false,32,0);
            GLES30.glVertexAttribPointer(1,3,GLES30.GL_FLOAT,false,32,12);
            GLES30.glVertexAttribPointer(2,2,GLES30.GL_FLOAT,false,32,24);
            GLES30.glGenBuffers(1,handles,0);mesh.ibo=handles[0];
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER,mesh.ibo);
            ByteBuffer indicesBuffer=ByteBuffer.allocateDirect(ib).order(ByteOrder.nativeOrder());
            src=data.slice();src.limit(ib);indicesBuffer.put(src).flip();data.position(data.position()+ib);
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER,ib,indicesBuffer,GLES30.GL_STATIC_DRAW);
        }
        if(data.hasRemaining()) throw new IllegalStateException("Trailing model data");
        GLES30.glBindVertexArray(0);
        if(GLES30.glGetError()!=GLES30.GL_NO_ERROR) throw new IllegalStateException("GPU model upload failed");
    }

    void draw(int width,int height,float yaw,float pitch) {
        float extent=Math.min(width,height)*.92f;
        Matrix.setIdentityM(model,0);
        Matrix.rotateM(model,0,yaw,0,1,0);
        Matrix.rotateM(model,0,-pitch,1,0,0);
        Matrix.orthoM(projection,0,-width/extent,width/extent,-height/extent,height/extent,-4,4);
        GLES30.glViewport(0,0,width,height);
        GLES30.glClearColor(0,0,0,0);
        GLES30.glDepthMask(true);
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT|GLES30.GL_DEPTH_BUFFER_BIT);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        GLES30.glDisable(GLES30.GL_CULL_FACE);
        GLES30.glUseProgram(program);
        GLES30.glUniformMatrix4fv(modelUniform,1,false,model,0);
        GLES30.glUniformMatrix4fv(projectionUniform,1,false,projection,0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,texture);
        GLES30.glDisable(GLES30.GL_BLEND);
        for(Mesh mesh:meshes) if((mesh.flags&2)==0) drawMesh(mesh);
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_ONE,GLES30.GL_ONE_MINUS_SRC_ALPHA);
        GLES30.glDepthMask(false);
        for(Mesh mesh:meshes) if((mesh.flags&2)!=0) drawMesh(mesh);
        GLES30.glDepthMask(true);
        GLES30.glDisable(GLES30.GL_BLEND);
        GLES30.glBindVertexArray(0);
    }

    private void drawMesh(Mesh mesh) {
        GLES30.glUniform4fv(colorUniform,1,mesh.color,0);
        GLES30.glUniform4fv(propertiesUniform,1,mesh.properties,0);
        GLES30.glUniform1i(texturedUniform,mesh.flags&1);
        GLES30.glBindVertexArray(mesh.vao);
        GLES30.glDrawElements(GLES30.GL_TRIANGLES,mesh.count,GLES30.GL_UNSIGNED_SHORT,0);
    }
    private static int compile(int type,String source) {
        int shader=GLES30.glCreateShader(type);
        GLES30.glShaderSource(shader,source);
        GLES30.glCompileShader(shader);
        int[] result=new int[1];
        GLES30.glGetShaderiv(shader,GLES30.GL_COMPILE_STATUS,result,0);
        if(result[0]==0) throw new IllegalStateException("Claude shader: "+GLES30.glGetShaderInfoLog(shader));
        return shader;
    }
    private static int link() {
        int v=compile(GLES30.GL_VERTEX_SHADER,VERTEX),f=compile(GLES30.GL_FRAGMENT_SHADER,FRAGMENT);
        int p=GLES30.glCreateProgram();
        GLES30.glAttachShader(p,v); GLES30.glAttachShader(p,f); GLES30.glLinkProgram(p);
        GLES30.glDeleteShader(v); GLES30.glDeleteShader(f);
        int[] linked=new int[1]; GLES30.glGetProgramiv(p,GLES30.GL_LINK_STATUS,linked,0);
        if(linked[0]==0) throw new IllegalStateException("Claude shader link: "+GLES30.glGetProgramInfoLog(p));
        return p;
    }
}
