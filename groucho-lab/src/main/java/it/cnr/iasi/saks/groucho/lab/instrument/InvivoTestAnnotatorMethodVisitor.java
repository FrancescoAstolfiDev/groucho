/* 
 * This file is part of the GROUCHO project.
 * 
 * GROUCHO is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * 
 * GROUCHO is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public License
 * along with GROUCHO.  If not, see <https://www.gnu.org/licenses/>
 *
 */
package it.cnr.iasi.saks.groucho.lab.instrument;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import it.cnr.iasi.saks.groucho.annotation.TestableInVivo;
import it.cnr.iasi.saks.groucho.lab.instrument.config.InstrumentModelStore;
import it.cnr.iasi.saks.groucho.lab.instrument.model.AnnotatedMethodModel;
import it.cnr.iasi.saks.groucho.lab.instrument.model.TestableInvivoModel;

public class InvivoTestAnnotatorMethodVisitor extends MethodVisitor {

	private String className;
	private String methodName;
	private Type[] methodSignature;
		
	private String targetAnnotationName;
	private String internalAnnotationType;
    private boolean isAnnotationPresent;
	
	private TestableInvivoModel annotationValues;
	
	private AnnotatedMethodModel annotatedMethodModel;
	
	public InvivoTestAnnotatorMethodVisitor(MethodVisitor mv, String className, String methodName, Type[] signature) {
		super(Opcodes.ASM5, mv);

		this.methodName = methodName;
		this.className = className;
		this.methodSignature = signature;
				
		this.targetAnnotationName = Type.getType(TestableInVivo.class).getInternalName();
		this.internalAnnotationType = "L"+ targetAnnotationName + ";";

		this.isAnnotationPresent = false;
		this.annotatedMethodModel = null;
	}
	
	@Override
	public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
		// 1. check method for annotation @TestableInVivo
		// 2. if annotation is already present, the flag is marked
		
		if ((this.internalAnnotationType.equals(desc)) && (visible)) {
		    this.isAnnotationPresent = true;
		}				
		return super.visitAnnotation(desc, visible);
	}

	public boolean isTestableInvivoAnnotationPresent() {
		return this.isAnnotationPresent;
	}
	
	@Override
	public void visitCode() {
		this.mv.visitCode();
		// 3. if annotation is not present, add it.
		boolean injectAnnotation = (!this.isTestableInvivoAnnotationPresent()) && (this.isMethodSubjectToInvivo());
		if (injectAnnotation){
			try {
				this.retriveAnnotationValues();
				this.instrumentingMessage();
				this.applyInstrumentation();
			} catch (IllegalStateException e) {
				e.printStackTrace();
			} catch (Throwable t) {
				t.printStackTrace();
			}	
		}	
	}

	private void retriveAnnotationValues() throws IllegalStateException{
		this.annotationValues = this.annotatedMethodModel.getAnnotation();
		if (this.annotationValues == null) {
			throw new IllegalStateException("No @" + TestableInVivo.class.getSimpleName() + " values configured for " + this.className + "." + this.methodName);
		}
	}	
	
	/*
	 * The whole context of the configured annotation: every element declared by
	 * TestableInVivo is read, by reflection, from the field of TestableInvivoModel
	 * with the same name. An element with no matching field, or whose value is null,
	 * is left out, so the annotation keeps its declared default.
	 */
	private Map<String, Object> annotationElementValues() throws ReflectiveOperationException {
		Map<String, Object> values = new LinkedHashMap<String, Object>();
		for (Method element : TestableInVivo.class.getDeclaredMethods()) {
			String name = element.getName();
			Field field;
			try {
				field = TestableInvivoModel.class.getDeclaredField(name);
			} catch (NoSuchFieldException e) {
				continue;
			}
			field.setAccessible(true);
			Object value = field.get(this.annotationValues);
			if (value != null) {
				values.put(name, value);
			}
		}
		return values;
	}

	private void applyInstrumentation() throws ReflectiveOperationException {
		AnnotationVisitor av = mv.visitAnnotation(this.internalAnnotationType, true);
		for (Map.Entry<String, Object> entry : this.annotationElementValues().entrySet()) {
			av.visit(entry.getKey(), entry.getValue());
		}
		av.visitEnd();
	}

	private void instrumentingMessage() throws ReflectiveOperationException {
		String retrivedSignatureAsAString = Arrays.toString(this.methodSignature);
		StringBuilder elements = new StringBuilder();
		for (Map.Entry<String, Object> entry : this.annotationElementValues().entrySet()) {
			if (elements.length() > 0) {
				elements.append(", ");
			}
			elements.append(entry.getKey()).append("=").append(entry.getValue());
		}
		System.out.println("[" + this.getClass().getName() + "] Annotating as @" + TestableInVivo.class.getName()
				+ "(" + elements + ") - " + this.className + "." + this.methodName + "(" + retrivedSignatureAsAString + ")");
	}

	private boolean isMethodSubjectToInvivo() {		
		this.annotatedMethodModel = InstrumentModelStore.getInstance().retreiveMethodInstrumentable(this.className, this.methodName);
		
		return this.annotatedMethodModel != null;
	}

}